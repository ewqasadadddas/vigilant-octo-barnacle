# AppleCore 1.1.1 patch

Source patch for the shipped `AppleCore-1.1.0.jar`. Only the changed files live here: the build compiles them
against the original jar and overlays them onto it, so every other class stays byte-identical.

## What it fixes

- **Warp menus with the "flags" resource pack.** That build of the bordo pack ships 240 px menu backgrounds, which
  need a title offset of -40 instead of -8. The core ignored `resource-pack.menu-style`, so the background was drawn
  32 px to the right of the slots. The option is now supported (`classic`, the default, or `flags`); with `flags`
  the core shifts the background in every menu title itself, `messages.yml` stays as it is.
- **AppleAuction could not use AppleCore money.** AppleAuction calls the Vault economy provider reflectively through
  `getClass()`. `AppleEconomy` was package-private, so every call failed with `IllegalAccessException` and buyers
  were told they had no money. The class is now public.

## Build

    mvn package -Doriginal.jar=/path/to/AppleCore-1.1.0.jar

The plugin is written to `target/AppleCore-1.1.1.jar`. Without `-Doriginal.jar` the build looks for
`original/AppleCore-1.1.0.jar`, which is git-ignored.

## Install

1. Replace `plugins/AppleCore-1.1.0.jar` with `AppleCore-1.1.1.jar` and restart the server.
2. With the flags pack, add `menu-style: flags` under `resource-pack:` in `plugins/AppleCore/config.yml` and run
   `/applecore reload`.
