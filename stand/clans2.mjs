// Clans: shared storage seen by two looks at once, levels, homes in the wilds, armour colours, rights, leaving
import { cmd, con, find, flat, join, label, log, show, sleep } from './lib.mjs'
const a = await join('Boss1'), b = await join('Mate1', { pack: false })
const click = async (bot, rx, button = 0, wait = 900) => { const w = bot.currentWindow, i = typeof rx === 'number' ? rx : find(w, rx); if (i < 0) { log(bot.username, 'no item', rx); return } log(bot.username, 'click', i, rx); bot.clickWindow(i, button, 0).catch(() => {}); await sleep(wait) }
const loreOf = (bot, i) => { const s = bot.currentWindow.slots[i]; return flat(s.customLore ?? s.componentMap?.get('lore')?.data) }
const look = bot => log(bot.username, 'sees', bot.currentWindow ? show(bot.currentWindow) : 'nothing'), lore = (bot, rx) => { const w = bot.currentWindow, i = typeof rx === 'number' ? w.slots[rx] : w.slots[find(w, rx)]; log(bot.username, 'lore', label(i), '|', flat(i.customLore ?? i.componentMap?.get('lore')?.data).slice(0, 400)) }
con('execute in minecraft:overworld run minecraft:tp Boss1 3000 150 3000'); con('execute in minecraft:overworld run minecraft:tp Mate1 3000 150 3000'); con('gamemode creative Boss1'); con('gamemode creative Mate1'); await sleep(3000); con('gamemode survival Boss1'); con('gamemode survival Mate1')
await cmd(a, '/clan sethome base'); await cmd(a, '/clan sethome two'); con('minecraft:tp Mate1 3100 150 3100'); await sleep(1500); await cmd(b, '/clan home base', 9500); log('Mate1 at', b.entity.position)
await cmd(a, '/clan menu'); look(a); lore(a, /Клан/); lore(a, /Топ/); await click(a, /Участники/); look(a); await click(a, /Mate1/); look(a); lore(a, /Mate1/); await click(a, /Разрешения/); look(a); if (/Выкл/.test(loreOf(a, 34))) await click(a, 34); lore(a, 34); await click(a, /Следующие/); look(a)
await cmd(a, '/clan levels'); look(a); lore(a, /Уровень 1 /); lore(a, /Уровень 3 /); await click(a, /Уровень 1 /); look(a); await click(a, 0, 0, 1500); con('clan-admin Lunar exp 1500'); await sleep(800); await cmd(a, '/clan levels'); look(a); lore(a, /Уровень клана/)
con('minecraft:clear Boss1'); con('minecraft:clear Mate1'); con('minecraft:give Boss1 diamond 32'); con('minecraft:give Mate1 emerald 16'); con('minecraft:give Mate1 white_shulker_box'); await sleep(600)
await cmd(a, '/clan storage'); await cmd(b, '/clan storage'); look(a); look(b)
const own = (w, n) => w.slots.findIndex((s, i) => i >= w.inventoryStart && s?.name === n)
a.clickWindow(own(a.currentWindow, 'diamond'), 0, 1).catch(() => {}); b.clickWindow(own(b.currentWindow, 'emerald'), 0, 1).catch(() => {}); await sleep(1000); look(a); look(b)
b.clickWindow(own(b.currentWindow, 'white_shulker_box'), 0, 1).catch(() => {}); await sleep(700)
const d = find(b.currentWindow, /^ ?diamond/); a.clickWindow(find(a.currentWindow, /diamond/), 0, 1).catch(() => {}); b.clickWindow(d, 0, 1).catch(() => {}); await sleep(1000); look(a); look(b)
con('minecraft:clear Boss1 diamond 0'); con('minecraft:clear Mate1 diamond 0'); await sleep(500)
await click(a, 39); look(a); await click(a, 0, 0, 1200); look(a)
b.closeWindow(b.currentWindow); a.closeWindow(a.currentWindow); await sleep(300)
con('minecraft:give Boss1 obsidian 64'); con('minecraft:give Boss1 gold_nugget 64'); await cmd(a, '/clan errands'); look(a); for (const s of [20, 21, 22, 23, 24]) lore(a, s)
await cmd(b, '/clan leave'); await cmd(b, '/clan leave accept'); await cmd(b, '/cc тест'); await cmd(a, '/clan history'); await cmd(a, '/clan disband'); await cmd(a, '/clan disband accept'); await cmd(a, '/clan info')
a.quit(); b.quit(); await sleep(500); process.exit()
