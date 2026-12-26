// Every special item of LunarixCore must be readable: hands each of them to a player
import { readFileSync } from 'node:fs'; import { con, join, label, log, sleep, flat } from './lib.mjs'
const a = await join('Items1', { quiet: true }), ids = readFileSync('/tmp/ids.txt', 'utf8').split('\n'); let odd = 0
for (let i = 0; i < ids.length; i += 30) { con('minecraft:clear Items1'); await sleep(300); for (const id of ids.slice(i, i + 30)) { con(`lunarix give ${id} Items1`); await sleep(25) } await sleep(700); const have = a.inventory.items(); if (have.length < Math.min(30, ids.length - i)) log('only', have.length, 'of', Math.min(30, ids.length - i), 'from', ids[i]); for (const it of have) if (it.name === 'barrier' || !label(it)) { odd++; log('odd', it.name) } if (i === 0) log(have.slice(0, 6).map(i => `${label(i)}<${i.name}> ${flat(i.customLore ?? '').slice(0, 60)}`).join(' | ')) }
log('odd items:', odd); con('minecraft:clear Items1'); a.quit(); await sleep(300); process.exit()
