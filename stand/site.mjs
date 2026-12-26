// Starts a main event, says where it stands and leaves it there: node site.mjs <id> [seconds to look]
import { con, join, log, sleep } from './lib.mjs'
const [id, seconds = 6] = process.argv.slice(2), a = await join('Site1', { quiet: true }); let spot
a.on('message', m => { const s = m.toString(), c = /(-?\d+) (-?\d+) (-?\d+)\]?\s*$/.exec(s); if (c) spot = c.slice(1).join(' ') })
con('gamemode spectator Site1'); con('event stop'); await sleep(1500); con(`event start ${id} legendary`); await sleep(9000); con('event skip'); await sleep(7000); log('spot', spot)
if (spot) con(`execute in minecraft:overworld run minecraft:tp Site1 ${spot}`); await sleep(seconds * 1000); con('save-all flush'); await sleep(4000); a.quit(); await sleep(300); process.exit()
