import { at, cmd, con, flat, join, log, sleep } from './lib.mjs'; import { Vec3 } from 'vec3'
const a = await join('Owner1'), b = await join('Raider1'); a.on('actionBar', m => log('Owner1 bar', flat(m.json))); b.on('actionBar', m => log('Raider1 bar', flat(m.json)))
const X = 700, Z = 700, Y = 150
con(`execute in minecraft:overworld run fill ${X - 12} ${Y - 1} ${Z - 12} ${X + 12} ${Y - 1} ${Z + 12} grass_block`); con(`execute in minecraft:overworld run forceload add ${X} ${Z}`); await sleep(800); con(`execute in minecraft:overworld run fill ${X - 12} ${Y - 1} ${Z - 12} ${X + 12} ${Y - 1} ${Z + 12} grass_block`); await sleep(400)
con(`execute in minecraft:overworld run minecraft:tp Owner1 ${X} ${Y} ${Z}`); con(`execute in minecraft:overworld run minecraft:tp Raider1 ${X + 9} ${Y} ${Z}`); con('minecraft:give Owner1 iron_block 3'); con('minecraft:give Raider1 diamond_pickaxe'); con('minecraft:give Raider1 dirt 5'); await sleep(2500)
const put = async (bot, item, x, z) => { const i = bot.inventory.items().find(i => i.name === item); await bot.equip(i, 'hand'); await bot.placeBlock(bot.blockAt(new Vec3(x, Y - 1, z)), new Vec3(0, 1, 0)).catch(e => log(bot.username, 'place:', e.message.slice(0, 90))); await sleep(700); log(bot.username, 'put', item, '->', bot.blockAt(new Vec3(x, Y, z))?.name) }
await put(a, 'iron_block', X + 1, Z); await cmd(a, '/ps list', 500); await cmd(a, '/ps info', 500); con('dh list'); 
b.setControlState('back', false); con(`execute in minecraft:overworld run minecraft:tp Raider1 ${X + 3} ${Y} ${Z}`); await sleep(700); await put(b, 'dirt', X + 2, Z + 1)
await b.equip(b.inventory.items().find(i => i.name === 'diamond_pickaxe'), 'hand'); await Promise.race([b.dig(b.blockAt(new Vec3(X + 1, Y, Z))), sleep(4000)]).catch(e => log('dig', e.message)); await sleep(500); log('region block still', a.blockAt(new Vec3(X + 1, Y, Z))?.name)
await cmd(b, '/sethome x', 400); await cmd(a, '/ps add Raider1', 500); await cmd(b, '/ps accept Owner1', 600); await cmd(a, '/ps info', 500); await put(b, 'dirt', X + 2, Z + 1)
await cmd(a, '/ps rename Крепость', 500); await cmd(a, '/ps rem Raider1', 500); await cmd(a, '/ps show', 500)
await put(a, 'iron_block', X - 7, Z); await cmd(a, '/ps list', 500)
con(`execute in minecraft:overworld run summon tnt ${X + 1} ${Y} ${Z + 1} {fuse:10}`); await sleep(2500); log('after tnt', a.blockAt(new Vec3(X + 1, Y, Z))?.name); await cmd(a, '/ps list', 500)
await cmd(a, '/ps delete 2', 600); await cmd(a, '/ps list', 400); await cmd(a, '/ps', 500); a.quit(); b.quit(); await sleep(400); process.exit()
