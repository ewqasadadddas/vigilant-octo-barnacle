import { cmd, con, find, flat, join, log, show, sleep, at } from './lib.mjs'
const a = await join('Seller1', { pack: false }), b = await join('Buyer1')
for (const c of ['/menu', '/rtp', '/warps', '/shop', '/case', '/donate']) { const w = await cmd(a, c, 1300); log(w ? show(w).slice(0, 700) : 'NO WINDOW'); if (w) a.closeWindow(w); await sleep(150) }
con('minecraft:give Seller1 diamond_sword 1'); con('minecraft:give Seller1 dirt 32'); con('eco give Buyer1 90000'); await sleep(8500)
a.setQuickBarSlot(0); await cmd(a, '/ah sell 50000', 1500); await cmd(a, '/ah sell 50000', 1500)
let w = await cmd(a, '/ah', 1500); log(w ? show(w) : 'none'); if (w) a.closeWindow(w)
w = await cmd(b, '/ah', 1500); log(w ? show(w) : 'none'); let i = find(w, /diamond_sword/); log('sword in slot', i, JSON.stringify(w.slots[i]?.customLore?.map?.(flat) ?? flat(w.slots[i]?.customLore)))
await b.clickWindow(i, 0, 0).catch(e => log(e.message)); await sleep(1500); w = b.currentWindow; log('confirm', w ? show(w) : 'none'); i = find(w, /yпить|Купить/i); await b.clickWindow(i, 0, 0).catch(e => log(e.message)); await sleep(1500)
log('buyer has', b.inventory.items().map(x => x.name + 'x' + x.count).join(' ')); await cmd(b, '/balance', 700); await cmd(a, '/balance', 700)
await cmd(a, '/ah sell 100', 300); w = await cmd(b, '/ah rent', 1500); log(w ? show(w).slice(0, 400) : 'none'); a.quit(); b.quit(); await sleep(400); process.exit()
