// Father Frost: throws things and presents, a present gives something
import { con, join, label, log, sleep } from './lib.mjs'
const a = await join('Snow1', { quiet: true }), V = a.entity.position.constructor; let spot
a.on('message', m => { const s = m.toString(), c = /(-?\d+) (-?\d+) (-?\d+)\s*$/.exec(s); if (c) spot = new V(+c[1], +c[2], +c[3]); if (!/[╔╚]|^ ?║ *$|Server:/.test(s)) log('<<', s) })
con('gamemode survival Snow1'); con('minecraft:clear Snow1'); con('event stop'); await sleep(1500); con('event start santa legendary'); await sleep(9000); con('event skip'); for (let i = 0; i < 60 && !spot; i++) await sleep(1000); await sleep(1500)
con(`execute in minecraft:overworld run minecraft:tp Snow1 ${spot.x} ${spot.y + 1} ${spot.z}`); con('effect give Snow1 resistance 600 4'); await sleep(3000); con('event skip'); await sleep(22000)
const items = () => Object.values(a.entities).filter(e => e.name === 'item'); log('thrown', items().map(e => e.getDroppedItem?.()?.name).join(' ')); con('execute as @e[type=item] run minecraft:tp @s Snow1'); await sleep(4000)
log('have', a.inventory.items().map(i => `${label(i) || i.name} x${i.count}`).join(', ')); const gift = a.inventory.items().find(i => /Подарок/.test(label(i))); if (gift) { const before = a.inventory.items().length; await a.equip(gift, 'hand'); a.activateItem(); await sleep(1200); log('unwrapped', before, '->', a.inventory.items().length, a.inventory.items().map(i => label(i) || i.name).join(', ')) } else log('no present')
con('event skip'); await sleep(5000); log('snow left', a.findBlocks({ matching: a.registry.blocksByName.snow_block.id, maxDistance: 40, count: 50 }).length); con('minecraft:clear Snow1'); a.quit(); await sleep(300); process.exit()
