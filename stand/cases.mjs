import { at, cmd, con, find, flat, join, log, show, sleep } from './lib.mjs'; import { Vec3 } from 'vec3'
const a = await join('Lucky1'); con('execute in minecraft:spawn run minecraft:tp Lucky1 -21.5 87 31.5'); con('minecraft:gamemode survival Lucky1'); con('clear Lucky1'); await sleep(1500)
const have = () => a.inventory.items().map(i => `${flat(i.customName).slice(0, 30) || i.name} x${i.count}`).join(' | ')
con('lunarixcases give Lucky1 resurses 2'); con('lunarixcases give Lucky1 talismans'); con('lunarixcases givekey Lucky1 money 1'); await sleep(700)
const block = z => a.blockAt(new Vec3(-24, 87, z)), use = async z => { await a.lookAt(new Vec3(-23.5, 87.8, z + 0.5), true); await a.activateBlock(block(z)).catch(e => log('use', e.message.slice(0, 80))); await sleep(900); return a.currentWindow }
log('block', block(31)?.name); let i = a.inventory.items().find(i => /люч/.test(flat(i.customName))); if (i) { await a.equip(i, 'hand'); await use(31) } else log('no key item', have())
await a.unequip('hand').catch(() => {}); let w = await use(31); log(w ? show(w) : 'no menu'); let s = find(w, /Талисман/); log('lore', JSON.stringify((w.slots[s]?.customLore ?? []).map?.(flat))); await a.clickWindow(s, 1, 0).catch(() => {}); await sleep(700); log('after right click', have()); w = a.currentWindow; if (w) a.closeWindow(w)
const looks = process.argv[2] ? process.argv[2].split(',') : ['swords', 'chests', 'tnt', 'cauldrons', 'vases', 'creepers', 'randmobs', 'skeletons', 'snowgolems', 'endermen', 'bees', 'illusioners', 'silverfish']
con('minecraft:op Lucky1'); await sleep(300)
for (const look of looks) {
  a.chat(`/lunarixcases play resurses ${look}`); const t = Date.now(); let bar = 0, hits = 0, won = false; const onMsg = m => { if (/Выигрыш/.test(m.toString())) { won = true; log(look, 'WON after', ((Date.now() - t) / 1000).toFixed(1), 's:', m.toString().trim()) } }; a.on('message', onMsg)
  for (let k = 0; k < 150 && !won; k++) { await sleep(300)
    const near = Object.values(a.entities).filter(e => e !== a.entity && e.position.distanceTo(new Vec3(-23.5, 88, 31.5)) < 5.5 && !/display|item$|arrow|guardian|player|tnt|tropical/.test(e.name ?? '')); const blocks = [[1, 3], [-1, 3], [-3, 1], [-3, -1], [-1, -3], [1, -3], [3, -1], [3, 1]].map(([x, z]) => a.blockAt(new Vec3(-24 + x, 87, 31 + z))).filter(b => b && b.name !== 'air')
    if (Date.now() - t > 2500 && k % 4 === 0) { const e = near.sort((p, q) => p.position.distanceTo(a.entity.position) - q.position.distanceTo(a.entity.position))[0]; if (e) { a.attack(e); hits++ } if (blocks[0]) { a._client.write('block_dig', { status: 0, location: blocks[0].position, face: 1, sequence: 0 }); hits++ } }
    if (k === 20) log(look, 'sees', [...new Set(near.map(e => e.name))].join(',') || '-', 'blocks', [...new Set(blocks.map(b => b.name))].join(',') || '-') }
  if (!won) log(look, 'NOT WON, hits', hits); await sleep(7500); a.off('message', onMsg)
  const left = [[1, 3], [-1, 3], [-3, 1], [-3, -1], [-1, -3], [1, -3], [3, -1], [3, 1], [0, 0]].map(([x, z]) => a.blockAt(new Vec3(-24 + x, 87, 31 + z))?.name).filter(n => n !== 'air'); if (left.join() !== 'end_portal_frame') log(look, 'LEFT BLOCKS', left.join()) }
con('minecraft:deop Lucky1'); log('have', have()); a.quit(); await sleep(400); process.exit()
