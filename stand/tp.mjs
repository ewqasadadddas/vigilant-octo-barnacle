import { at, cmd, con, find, flat, join, log, show, sleep } from './lib.mjs'
const bot = await join('Teleporter1', { pack: false }), wait = async (what, ms, ok) => { for (let i = 0; i < ms / 250; i++) { if (ok()) { log(what, 'ok at', at(bot), 'hp', bot.health.toFixed(0)); return true } await sleep(250) } log(what, 'FAILED at', at(bot)); return false }
let bar = ''; bot.on('bossBarCreated', b => { bar = flat(b.title?.json ?? b.title); log('bossbar', bar) }); bot.on('bossBarDeleted', () => log('bossbar gone')); bot.on('title', (t, k) => log('title', k, typeof t === 'string' ? flat(JSON.parse(t.startsWith('{') || t.startsWith('"') ? t : '"' + t + '"')) : flat(t)))
for (const c of ['/menu', '/warps', '/rtp', '/shop', '/donate', '/case', '/palach', '/znahar', '/ah']) { const w = await cmd(bot, c, 1400); log(w ? show(w).slice(0, 330) : 'NO WINDOW'); if (w) bot.closeWindow(w); await sleep(200) }
const far = () => Math.abs(bot.entity.position.x) + Math.abs(bot.entity.position.z) > 90
await cmd(bot, '/warp', 500); await cmd(bot, '/warp stash', 300); await wait('warp after countdown', 9000, () => Math.abs(bot.entity.position.x - 20) < 14 && bot.entity.position.x > 5)
await cmd(bot, '/spawn', 1500); await cmd(bot, '/delay-stop', 700)
await cmd(bot, '/rtp big', 700); con('eco give Teleporter1 1000000'); await sleep(500); await cmd(bot, '/rtp big', 700); await cmd(bot, '/rtp big', 300); await wait('rtp big', 20000, () => far()); await sleep(6000); log('landed', at(bot), 'hp', bot.health); await cmd(bot, '/balance', 700)
await cmd(bot, '/rtp small', 600); await sleep(9500); await cmd(bot, '/rtp small', 300); const p = bot.entity.position.clone(); await wait('rtp small', 20000, () => bot.entity.position.distanceTo(p) > 80); await sleep(9000)
await cmd(bot, '/rtp nether', 700); await cmd(bot, '/rtp nether', 300); await sleep(9000); log('nether?', bot.game.dimension, at(bot)); await sleep(3000)
await cmd(bot, '/rtp copper_dungeon', 700); await cmd(bot, '/rtp copper_dungeon', 300); await sleep(8000); log('copper', bot.game.dimension, at(bot), 'floor', bot.blockAt(bot.entity.position.offset(0, -1, 0))?.name)
con('execute in minecraft:spawn run minecraft:tp Teleporter1 0.5 86 33.5'); await sleep(1000); const t = Date.now(); await wait('pit', 15000, () => far()); log('pit took', Date.now() - t, 'ms')
await sleep(1000); bot.quit(); await sleep(400); process.exit()
