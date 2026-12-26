// Shared pieces of the stand bots
import { appendFileSync, writeFileSync } from 'node:fs'; import mineflayer from 'mineflayer'
export const sleep = ms => new Promise(r => setTimeout(r, ms)), t0 = Date.now(), log = (...a) => console.log(((Date.now() - t0) / 1000).toFixed(1).padStart(5) + 's', ...a)
export const con = s => writeFileSync('/home/murmur/dev/stand/server/console', s + '\n')
export const flat = n => n == null ? '' : typeof n !== 'object' ? String(n) : Array.isArray(n) ? n.map(flat).join('') : 'type' in n && 'value' in n ? flat(n.value) : flat(n.text ?? n.translate ?? n[''] ?? '') + flat(n.with) + flat(n.extra)
export async function join(name, { pack = true, quiet = false } = {}) {
  const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: name, auth: 'offline', version: '1.21.11', declinePack: !pack })
  bot.on('kicked', r => log(name, 'kicked', JSON.stringify(r))); bot.on('error', e => log(name, 'error', e.message))
  if (!quiet) bot.on('message', m => log(name, '<<', m.toString().replace(/\n/g, ' / ')))
  await new Promise(r => bot.once('spawn', r)); await sleep(2500); return bot
}
export const at = b => { const p = b.entity.position; return [p.x, p.y, p.z].map(v => v.toFixed(1)).join(' ') }
export const label = i => flat(i.customName) || flat(i.componentMap?.get('item_name')?.data)
export const slots = w => w.slots.slice(0, w.inventoryStart)
export const show = w => { const c = new Map(); for (const i of slots(w)) if (i) { const k = `${label(i).trim() || i.name}<${i.name}>`; c.set(k, (c.get(k) ?? 0) + 1) } return `${w.inventoryStart} «${flat(w.title)}» ` + [...c].map(([k, n]) => k + (n > 1 ? `x${n}` : '')).join(' | ') }
export const find = (w, rx) => w.slots.slice(0, w.inventoryStart).findIndex(i => i && rx.test(label(i) + ' ' + i.name))
export async function cmd(bot, c, wait = 1500) { log(bot.username, '>', c); bot.chat(c); await sleep(wait); return bot.currentWindow }
