import { cmd, con, find, flat, join, log, show, sleep, at } from './lib.mjs'
const [name, pack] = process.argv.slice(2), bot = await join(name, { pack: pack !== 'nopack' })
log('joined at', at(bot)); log('tab', Object.values(bot.players).map(p => flat(p.displayName?.json ?? p.displayName)).join('; ')); log('header', JSON.stringify(flat(bot.tablist.header.json)), JSON.stringify(flat(bot.tablist.footer.json)))
const sb = Object.values(bot.scoreboards ?? {}).find(s => s.items?.length > 5); log('board', flat(sb?.title)); for (const i of sb?.items ?? []) console.log('       ', flat(i.displayName?.json ?? i.displayName))
for (const c of ['/menu', '/warps', '/rtp', '/shop', '/donate', '/donshop', '/case', '/palach', '/znahar', '/darena']) { const w = await cmd(bot, c, 1400); log(w ? show(w).slice(0, 420) : 'NO WINDOW'); if (w) bot.closeWindow(w); await sleep(250) }
bot.quit(); await sleep(400); process.exit()
