// Events: node events.mjs <id> : a main event from the announcement to the end with a player standing next to it. The land must come back.
import { cmd, con, flat, join, label, log, show, sleep } from './lib.mjs'
const id = process.argv[2] ?? 'deathchest', a = await join('Event1', { quiet: true }), V = a.entity.position.constructor; let spot
const kinds = () => { const c = {}; for (const e of Object.values(a.entities)) if (e !== a.entity) { const n = e.name === 'item' ? 'item:' + (e.getDroppedItem?.()?.name ?? '') : e.name; c[n] = (c[n] ?? 0) + 1 } return JSON.stringify(c) }, sounds = new Map(), bars = new Map()
a._client.on('boss_bar', p => { if (p.action === 0) bars.set(p.entityUUID, p.title); if (p.action === 1) bars.delete(p.entityUUID); if (p.action === 3) bars.set(p.entityUUID, p.title) })
const state = t => log(t.padEnd(10), 'bars:', [...bars.values()].map(flat).join(' | ') || '-', '| hp', a.health, '| entities', kinds(), '| sounds', [...sounds.keys()].slice(-6).join(' ')), sample = () => { const r = []; for (let x = -12; x <= 12; x += 3) for (let z = -12; z <= 12; z += 3) for (let y = -4; y <= 8; y++) r.push(a.blockAt(spot.offset(x, y, z))?.name); return r }
a.on('message', m => { const s = m.toString(); const c = /координатах\S* (-?\d+) (-?\d+) (-?\d+)/.exec(s); if (c) spot = new V(+c[1], +c[2], +c[3]); if (!/[╔╚]|^ ?║ *$|Server:/.test(s)) log('<<', s) }); a.on('soundEffectHeard', n => sounds.set(n, 1)); a.on('hardcodedSoundEffectHeard', n => sounds.set('#' + n, 1))
con('gamemode survival Event1'); con('op Event1'); con('event stop'); await sleep(1500); con(`event start ${id} legendary`); await sleep(9000)
con('event skip'); await sleep(8000); if (id === 'deathchest') spot = new V(-233, 67, -4); log('spot', spot?.toString())
con(id === 'deathchest' ? 'execute in minecraft:spawn run minecraft:tp Event1 -236 69 -4' : `execute in minecraft:overworld run minecraft:tp Event1 ${spot.x + 7} ${spot.y + 14} ${spot.z}`); con('effect give Event1 resistance 600 4'); await sleep(3500)
state('started'); await sleep(12000); state('+12s'); con('minecraft:clear Event1'); await sleep(6000); state('+18s')
con('event skip'); await sleep(2500); state('open'); await sleep(8000); state('+8s')
// loot from the nearest chest
const sign = a.nearestEntity(e => e.name === 'text_display')?.position ?? a.entity.position, chests = a.findBlocks({ matching: a.registry.blocksByName.ender_chest.id, maxDistance: 60, count: 5 }).sort((p, q) => p.distanceTo(sign) - q.distanceTo(sign)); log('chests', chests.map(String).join(' ')); if (chests.length) {
  con(`execute in minecraft:${id === 'deathchest' ? 'spawn' : 'overworld'} run minecraft:tp Event1 ${chests[0].x + 1.5} ${chests[0].y + 1} ${chests[0].z + 0.5}`); await sleep(1500); await a.activateBlock(a.blockAt(chests[0])).catch(e => log(e.message)); await sleep(1500)
  const w = a.currentWindow; if (w) { log(show(w).slice(0, 600)); for (let i = 0, n = 0; i < w.inventoryStart && n < 5; i++) if (w.slots[i]) { a.clickWindow(i, 0, 0).catch(() => {}); n++; await sleep(600) } a.closeWindow(w); await sleep(300); log('took', a.inventory.items().map(i => `${label(i) || i.name} x${i.count}`).join(', ')) } else log('no window') }
if (id === 'volcano' || id === 'geyser') { await sleep(20000); state('+30s') }
const during = sample(); con('event skip'); await sleep(6000); state('end'); const after = sample(); log('blocks that changed back', during.filter((b, i) => b !== after[i]).length, 'of', during.length)
await cmd(a, '/event delay'); con('minecraft:kill @e[type=item]'); a.quit(); await sleep(300); process.exit()
