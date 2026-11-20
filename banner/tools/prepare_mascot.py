#!/usr/bin/env python3
"""Cut the mascot out of its black background and upscale it for the banner.

    prepare_mascot.py SOURCE OUTPUT.png [--weights RealESRGAN_x4plus_anime_6B.pth]

Needs pillow, numpy and scipy; with --weights also torch (the weights come from
the Real-ESRGAN v0.2.2.4 release). Without --weights the upscale is plain Lanczos.
"""
import argparse

import numpy as np
from PIL import Image
from scipy import ndimage as ndi

SCALE = 4
INK = np.array([8, 6, 4], np.float32) / 255  # outline colour, matches the art's own line work

# Distances below are in source pixels.
DARK = 0.10  # brightness under which a pixel may be background
LEAK = 2.0  # half-width of the narrowest opening the background fill may pass
SPECK = 12  # stray bright areas smaller than this are dropped
CLOSE = 7.0  # notches narrower than twice this are closed
OUTLINE = 1.25  # width of the outline added around the figure


def upscale_lanczos(rgb):
    img = Image.fromarray((rgb * 255 + 0.5).astype(np.uint8))
    img = img.resize((img.width * SCALE, img.height * SCALE), Image.LANCZOS)
    return np.asarray(img, np.float32) / 255


def _rrdbnet(blocks=6, feat=64, grow=32):
    """RRDBNet as published with Real-ESRGAN (x4, anime 6B variant)."""
    import torch
    from torch import nn
    from torch.nn import functional as F

    class DenseBlock(nn.Module):
        def __init__(self):
            super().__init__()
            self.conv1 = nn.Conv2d(feat, grow, 3, 1, 1)
            self.conv2 = nn.Conv2d(feat + grow, grow, 3, 1, 1)
            self.conv3 = nn.Conv2d(feat + 2 * grow, grow, 3, 1, 1)
            self.conv4 = nn.Conv2d(feat + 3 * grow, grow, 3, 1, 1)
            self.conv5 = nn.Conv2d(feat + 4 * grow, feat, 3, 1, 1)

        def forward(self, x):
            x1 = F.leaky_relu(self.conv1(x), 0.2)
            x2 = F.leaky_relu(self.conv2(torch.cat((x, x1), 1)), 0.2)
            x3 = F.leaky_relu(self.conv3(torch.cat((x, x1, x2), 1)), 0.2)
            x4 = F.leaky_relu(self.conv4(torch.cat((x, x1, x2, x3), 1)), 0.2)
            return self.conv5(torch.cat((x, x1, x2, x3, x4), 1)) * 0.2 + x

    class RRDB(nn.Module):
        def __init__(self):
            super().__init__()
            self.rdb1, self.rdb2, self.rdb3 = DenseBlock(), DenseBlock(), DenseBlock()

        def forward(self, x):
            return self.rdb3(self.rdb2(self.rdb1(x))) * 0.2 + x

    class Net(nn.Module):
        def __init__(self):
            super().__init__()
            self.conv_first = nn.Conv2d(3, feat, 3, 1, 1)
            self.body = nn.Sequential(*(RRDB() for _ in range(blocks)))
            self.conv_body = nn.Conv2d(feat, feat, 3, 1, 1)
            self.conv_up1 = nn.Conv2d(feat, feat, 3, 1, 1)
            self.conv_up2 = nn.Conv2d(feat, feat, 3, 1, 1)
            self.conv_hr = nn.Conv2d(feat, feat, 3, 1, 1)
            self.conv_last = nn.Conv2d(feat, 3, 3, 1, 1)

        def forward(self, x):
            x = self.conv_first(x)
            x = x + self.conv_body(self.body(x))
            x = F.leaky_relu(self.conv_up1(F.interpolate(x, scale_factor=2, mode="nearest")), 0.2)
            x = F.leaky_relu(self.conv_up2(F.interpolate(x, scale_factor=2, mode="nearest")), 0.2)
            return self.conv_last(F.leaky_relu(self.conv_hr(x), 0.2))

    return Net()


def upscale_esrgan(rgb, weights, tile=256, pad=16):
    import torch

    net = _rrdbnet()
    state = torch.load(weights, map_location="cpu", weights_only=True)
    net.load_state_dict(state.get("params_ema", state))
    net.eval()
    h, w = rgb.shape[:2]
    src = torch.from_numpy(np.ascontiguousarray(rgb.transpose(2, 0, 1)))[None]
    out = np.empty((h * SCALE, w * SCALE, 3), np.float32)
    with torch.inference_mode():
        for y in range(0, h, tile):
            for x in range(0, w, tile):
                y1, x1 = min(y + tile, h), min(x + tile, w)
                # Run each tile with a margin so seams fall outside the kept area.
                ty, tx = max(y - pad, 0), max(x - pad, 0)
                part = net(src[:, :, ty : min(y1 + pad, h), tx : min(x1 + pad, w)])[0]
                part = part.clamp_(0, 1).permute(1, 2, 0).numpy()
                oy, ox = (y - ty) * SCALE, (x - tx) * SCALE
                out[y * SCALE : y1 * SCALE, x * SCALE : x1 * SCALE] = part[
                    oy : oy + (y1 - y) * SCALE, ox : ox + (x1 - x) * SCALE
                ]
    # The network nudges saturation; pull broad colour back to the source.
    out += ndi.gaussian_filter(upscale_lanczos(rgb) - out, (6 * SCALE, 6 * SCALE, 0))
    return np.clip(out, 0, 1)


def cut_out(rgb, px=SCALE):
    """Return RGBA for an upscaled RGB image; px is the size of one source pixel."""
    value = ndi.gaussian_filter(rgb.max(axis=2), 0.5 * px)
    dark = value < DARK

    # Flood the background from the frame, but only through openings wider than
    # the art's outlines, so the fill cannot leak into dark shapes inside the figure.
    core = ndi.distance_transform_edt(dark) > LEAK * px
    labels, _ = ndi.label(core)
    frame = np.unique(np.concatenate([labels[0], labels[-1], labels[:, 0], labels[:, -1]]))
    flood = np.isin(labels, frame[frame > 0])
    background = dark & (ndi.distance_transform_edt(~flood) <= (LEAK + 1) * px)

    figure = ~background
    labels, count = ndi.label(figure)
    sizes = ndi.sum(figure, labels, np.arange(1, count + 1))
    figure = np.isin(labels, 1 + np.flatnonzero(sizes >= SPECK * px * px))

    # Black spots that touch the edge were flooded too: close those notches,
    # then let the shape run a little past the figure as an outline.
    grown = ndi.distance_transform_edt(~figure) <= CLOSE * px
    shape = ndi.distance_transform_edt(grown) > (CLOSE - OUTLINE) * px
    alpha = ndi.gaussian_filter(shape.astype(np.float32), 0.4 * px)
    keep = ndi.gaussian_filter(figure.astype(np.float32), 0.35 * px)[..., None]
    return np.dstack([rgb * keep + INK * (1 - keep), alpha])


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("source")
    parser.add_argument("output")
    parser.add_argument("--weights", help="Real-ESRGAN anime 6B weights; Lanczos is used when omitted")
    parser.add_argument("--height", type=int, default=1600, help="height of the trimmed cut-out in pixels")
    args = parser.parse_args()

    rgb = np.asarray(Image.open(args.source).convert("RGB"), np.float32) / 255
    big = upscale_esrgan(rgb, args.weights) if args.weights else upscale_lanczos(rgb)
    rgba = cut_out(big)
    ys, xs = np.nonzero(rgba[..., 3] > 1 / 255)
    rgba = rgba[ys.min() : ys.max() + 1, xs.min() : xs.max() + 1]
    img = Image.fromarray((rgba * 255 + 0.5).astype(np.uint8))
    img = img.resize((round(img.width * args.height / img.height), args.height), Image.LANCZOS)
    img.save(args.output, optimize=True)
    print(f"{args.output}: {img.width}x{img.height}")


if __name__ == "__main__":
    main()
