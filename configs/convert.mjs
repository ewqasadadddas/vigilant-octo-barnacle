// Builds our plugin configs from the texts of the BruhStudio build:
// node convert.mjs <dir with bruh/ and build/> <output plugins dir> <unpacked official BAuctionV2 jar>
// Only texts are taken. Theme placeholders become the default "Красочная" colours, the brand becomes lunarix.one.
import { existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { dirname, join, relative } from 'node:path'
import { gunzipSync, gzipSync } from 'node:zlib'
import YAML from 'yaml'

const [root, out, official] = process.argv.slice(2), bruh = join(root, 'bruh/plugins')
const read = f => readFileSync(f, 'utf8').replace(/\r\n/g, '\n')
const save = (f, s) => { mkdirSync(dirname(join(out, f)), { recursive: true }); writeFileSync(join(out, f), s) }
const walk = d => readdirSync(d, { withFileTypes: true }).flatMap(e => e.isDirectory() ? walk(join(d, e.name)) : [join(d, e.name)])
const yaml = o => YAML.stringify(o, { lineWidth: 0, aliasDuplicateObjects: false })

// ---------------------------------------------------------------- brand and theme
const variants = Object.fromEntries(JSON.parse(read(join(bruh, 'BruhTriton/placeholders.json'))).items.map(i => [i.key, i.binding]))
const TAG = /(<[^>]+>|&#[0-9a-f]{6}|&[0-9a-fk-or])/i
/** Puts "Lunarix.one" into the colour pattern of a name like "Aux<#CCCCCC>Time<gray>.su", letter by letter. */
function brand(template) {
  const [name, zone] = ['Lunarix', '.one']; let dot = false, n = 0, z = 0; const parts = template.split(TAG), last = parts.reduce((a, p, i) => i % 2 || !p ? a : i, 0)
  return parts.map((p, i) => i % 2 ? p : [...p].map(c => { dot ||= c === '.'; return dot ? zone[z++] ?? '' : name[n++] ?? '' }).join('') + (i === last ? (template.includes('.') ? zone.slice(z) : name.slice(n)) : '')).join('')
}
const LINKS = { 'site.domain': 'lunarix.one', 'link.website': 'lunarix.one', 'site.url': 'https://lunarix.one', 'link.telegram': 't.me/lunarixsmp', 'link.telegram.mc': 't.me/lunarixsmp', 'link.telegram.reward': 't.me/lunarixsmp', 'link.discord': 'discord.gg/lunarixsmp', 'link.vk': 'lunarix.one', 'server.address': 'mc.lunarix.one', 'brand.name': 'LunarixWorld' }
const triton = k => LINKS[k] ?? (variants[k]?.template ? brand(variants[k].template) : /upper/.test(k) ? 'LUNARIX.ONE' : 'lunarix.one')

const THEME = { primary: '<#FF0000>', accent: '<#FF6600>', text: '<#FFFFE6>', success: '<#00FF00>', danger: '<#FF0000>', highlight: '<#FFFF00>', muted: '<#8C8C8C>', border: '<#FF1A1A>', title: '<white>', action_danger: '<#FF0000>',
  outer_material: 'red_stained_glass_pane', inner_material: 'orange_stained_glass_pane', outer_name: `<gradient:#FF0000:#FF2900>${brand('Aux</gradient><gradient:#FF3D00:#FF4D00>Time</gradient><gradient:#FF3300:#FF0000>.su')}</gradient>`,
  inner_name: `<gradient:#FF5B00:#FF3300>${brand('Aux</gradient><gradient:#FF1E00:#FF1400>Time<white><gradient:#FF3300:#FF5B00>.su')}</gradient>`, confirm_name: `<#FF0000>${brand('Aux<#FFFFE6>Time<#FF0000>.su')}`, modifier_title_primary: '<#009900>', modifier_title_text: '<#4D4D4D>' }
Object.assign(THEME, Object.fromEntries([['beacon', 'Загадочный маяк', '#FF6600'], ['airdrop', 'Аирдроп', '#FF9800'], ['altar', 'Алтарь нежити', '#096457']].map(([k, n, c]) => [`event_${k}_header`, `<${c}> ╔═════════<b> ${n} </b>═════════╗`])), { event_altar_footer: '<#096457> ╚═══════════════════════════════╝' })
const colour = c => /^[0-9a-f]{6}$/i.test(c) ? `<#${c}>` : `<${c}>`
export const theme = s => s
  .replace(/%bruhfunsettings_worldcolor_\w+?_([0-9a-f]{6})%/gi, '&#$1').replace(/%bruhfunsettings_worldcolor_\w+%/g, '&#FF0000')
  .replace(/%bruhfunsettings_theme_(?:\w*?_)?gradient_\w*?([0-9a-f]{6})_([0-9a-f]{6})%/gi, '<gradient:#$1:#$2>')
  .replace(/%bruhfunsettings_theme_\w+?_or_(\w+)%/g, (_, c) => colour(c))
  .replace(/%bruhfunsettings_theme_(\w+)%/g, (m, k) => THEME[k] ?? (console.log('unknown theme key', k), '<white>'))
  .replace(/%bruhfunsettings_setting_resourcepack%/g, '%lunarix_rp%').replace(/%bruhfunsettings_style%/g, '0')
  .replace(/%triton_([\w.]+)%/g, (_, k) => triton(k))
  .replace(/%bruhfunwinter_snowflakes%/g, '%lunarix_snowflakes%').replace(/Анархия[- ]#?101/g, 'Анархия-1').replace(/1\.21\.4/g, '1.21.11')

// ---------------------------------------------------------------- special items that need no plugin of their own: LunarixCore gives them by name (/lunarix give)
/** SNBT string of one styled line: legacy and #rrggbb colours of the old configs become text components. */
function component(line) {
  const parts = []; let colour = 'white', bold = false, obf = false
  for (const p of line.replace(/&x((?:&[0-9a-f]){6})/gi, (_, h) => '#' + h.replace(/&/g, '')).replace(/&(#[0-9a-f]{6})/gi, '$1').split(/(#[0-9a-f]{6}|&[0-9a-fk-or])/i)) {
    if (/^#[0-9a-f]{6}$/i.test(p)) { colour = p; bold = obf = false } else if (/^&[0-9a-f]$/i.test(p)) { colour = 'black dark_blue dark_green dark_aqua dark_red dark_purple gold gray dark_gray blue green aqua red light_purple yellow white'.split(' ')[parseInt(p[1], 16)]; bold = obf = false }
    else if (/^&l$/i.test(p)) bold = true; else if (/^&k$/i.test(p)) obf = true; else if (/^&r$/i.test(p)) { colour = 'white'; bold = obf = false } else if (p) parts.push(`{text:${JSON.stringify(p)},color:"${colour}"${bold ? ',bold:true' : ''}${obf ? ',obfuscated:true' : ''},italic:false}`)
  }
  return parts.length ? `[${parts.join(',')}]` : '""'
}
const ATTR = { HEALTH_BOOST: 'max_health', JUMP_BOOST: 'jump_strength' }, OPERATION = { ADD_MULTIPLIER_BASE: 'add_multiplied_base', ADD_MULTIPLIER_TOTAL: 'add_multiplied_total' }
/** The talismans of both builds have the same format; those of BruhStudio win. */
const talismans = Object.fromEntries(['src/plugins/BetterTalismans', 'bruh/plugins/BruhFunTalismans'].flatMap(d => Object.entries(YAML.parse(theme(read(join(root, d, 'talismans.yml'))), { uniqueKeys: false }).Talismans)).map(([id, t]) => {
  const i = t.Item, head = i.Material === 'CUSTOM_HEAD', mods = (t.Modifiers ?? []).map((m, n) => { const v = Object.fromEntries(m.split('|').map(x => x.split('='))); return `{type:"minecraft:${ATTR[v.attribute] ?? v.attribute.toLowerCase()}",id:"lunarix:${id.toLowerCase()}_${n}",amount:${+v.value}d,operation:"${OPERATION[v.operation] ?? 'add_value'}",slot:"offhand"}` })
  const c = [`custom_name=${component(i.Displayname.replace(/\s*\n\s*/g, ' '))}`, `lore=[${(i.Lore ?? []).map(l => component(l.replace('второстпеной', 'второстепенной'))).join(',')}]`, `attribute_modifiers=[${mods.join(',')}]`, 'tooltip_display={hidden_components:["minecraft:attribute_modifiers"]}', 'enchantment_glint_override=true', 'max_stack_size=1']
  if (head) c.push(`profile={properties:[{name:"textures",value:"${i.Texture}"}]}`); else if (i['Custom-model-data']) c.push(`custom_model_data={floats:[${i['Custom-model-data']}.0f]}`)
  return [id, `${head ? 'player_head' : i.Material.toLowerCase().replace(/^totem$/, 'totem_of_undying')}[${c.join(',')}]`]
}))
const VANILLA = new Set('aqua_affinity bane_of_arthropods blast_protection breach channeling density depth_strider efficiency feather_falling fire_aspect fire_protection flame fortune frost_walker impaling infinity knockback looting loyalty luck_of_the_sea lure mending multishot piercing power projectile_protection protection punch quick_charge respiration riptide sharpness silk_touch smite soul_speed sweeping_edge swift_sneak thorns unbreaking vanishing_curse binding_curse wind_burst'.split(' '))
const EFFECTS = { SLOW: 'slowness', FAST_DIGGING: 'haste', SLOW_DIGGING: 'mining_fatigue', INCREASE_DAMAGE: 'strength', HEAL: 'instant_health', HARM: 'instant_damage', JUMP: 'jump_boost', CONFUSION: 'nausea', DAMAGE_RESISTANCE: 'resistance' }
/** An item of ExecutableItems as a string for ItemFactory; null if it has abilities only that plugin gives. */
function executable(s) {
  if (Object.keys(s.activators ?? {}).length || !s.material) return null
  const line = l => component(String(l).replace(/§/g, '&').replace(/\s*\n\s*/g, ' ')), ench = Object.values(s.enchantments ?? {}).map(e => [String(e.enchantment).toLowerCase().replace('minecraft:', ''), e.level]), own = ench.filter(([e]) => VANILLA.has(e)), effects = Object.values(s.potionSettings?.potionEffects ?? {}), hide = s.hiders ?? {}
  if (own.length < ench.length || /HEAD|SKULL/.test(s.material)) return null
  const lore = (s.lore ?? []).filter(l => !/^[&§]7[А-Яа-яЁё ]+( [IVX]+)?$/.test(l)) // names of foreign enchantments
  const hidden = [hide.hideAttributes && 'attribute_modifiers', hide.hideEnchantments && 'enchantments', hide.hidePotionEffects && 'potion_contents', hide.hideUnbreakable && 'unbreakable'].filter(Boolean)
  const c = [s.name && `custom_name=${line(s.name)}`, lore.length && `lore=[${lore.map(line)}]`, own.length && `${s.material === 'ENCHANTED_BOOK' ? 'stored_enchantments' : 'enchantments'}={${own.map(([e, l]) => `${e}:${l}`)}}`, s.unbreakable && 'unbreakable={}', s.glow && 'enchantment_glint_override=true', s.trim?.material && `trim={material:"${s.trim.material}",pattern:"${s.trim.pattern}"}`,
    effects.length && `potion_contents={custom_color:${s.potionSettings.potionColor},custom_effects:[${effects.map(e => `{id:"${EFFECTS[e.potionEffectType] ?? e.potionEffectType.toLowerCase()}",amplifier:${e.amplifier},duration:${e.duration}}`)}]}`, hidden.length && `tooltip_display={hidden_components:[${hidden.map(h => `"${h}"`)}]}`]
  return `${s.material.toLowerCase()}[${c.filter(Boolean).join(',')}]`
}
const items = Object.fromEntries(Object.entries(talismans).map(([id, t]) => ['talisman-' + id, t])), eiDir = join(bruh, 'ExecutableItems/items')
for (const f of readdirSync(eiDir).filter(f => /^(?!bcase|key_|silver|check|zagadochnyy).*\.yml$/.test(f))) { const t = executable(YAML.parse(theme(read(join(eiDir, f))), { uniqueKeys: false })); if (t) items[f.replace('.yml', '')] = t }
// the region blocks of the shop: their names are JSON in quotes, which the game now takes for plain text
for (const [, block, tail] of YAML.stringify(YAML.parse(theme(read(join(bruh, 'BMenu/menu/custom_items/special.yml')))), { lineWidth: 0, defaultStringType: 'PLAIN' }).matchAll(/minecraft:give %player_name% (\w+)\[(.*)\] \d+/g)) items['region-' + block] = `${block}[${tail.replace(/\\"/g, '"').replace(/'((?:\{|\[).*?(?:\}|\]))'(?=[,\]]|$)/g, '$1')}]`
save('LunarixCore/items.yml', yaml(items)); console.log('special items:', Object.keys(items).length)

// ---------------------------------------------------------------- menus
const SOON = "[MESSAGE] <#FF6600>[⌛]<#FFFFE6> Этот раздел скоро откроется!"
const RENAME = { 'auto_gen:9bbbc2cd-c93f-487f-81dc-009836ce0e51': 'warps' }
const KEEP = ['main/menu', 'teleports/', 'events_games/pvp', 'events_games/darena', 'events_games/donshop_events', 'events_games/summonable', 'custom_items/', 'shop/', 'cases/', 'professions/palach', 'help/', 'templates/default']
const menuDir = join(bruh, 'BMenu/menu')
const source = Object.fromEntries(walk(menuDir).map(f => [relative(menuDir, f).replace(/\\/g, '/').replace(/\.yml$/, ''), f]).filter(([k, f]) => f.endsWith('.yml') && KEEP.some(p => k.startsWith(p))))
const commands = s => s
  .replace(/\[CONSOLE\] ei give %player_name% zagadochnyy-mayak (\d+)/g, '[CONSOLE] event give beacon %player_name% $1').replace(/\[CONSOLE\] ei give %player_name% ([\w-]+)( \d+)?/g, (m, id, n) => items[id] ? `[CONSOLE] lunarix give ${id} %player_name%${n ?? ' 1'}` : m)
  .replace(/\[CONSOLE\] bruhfuntalismans give %player_name% (\w+)/g, (m, id) => talismans[id] ? `[CONSOLE] lunarix give talisman-${id} %player_name% 1` : m)
  .replace(/\[CONSOLE\] bruhfunevents give MiniEvent (\w+) %player_name% (\d+)/gi, '[CONSOLE] event give $1 %player_name% $2').replace(/bruhfunarena:(arena|spectate)/g, 'darena $1').replace(/%bruhfunevents_/g, '%lunarixevents_')
  .replace(/\[CONSOLE\] minecraft:give %player_name% (\w+)\[.*\] (\d+)/g, (m, block, n) => items['region-' + block] ? `[CONSOLE] lunarix give region-${block} %player_name% ${n}` : m).replace(/bruhfunmenu open/g, 'bmenu open').replace(/bruhfunauction:/g, 'bauc:').replace(/%bruhfunauction_/g, '%bauc_')
  .replace(/\[CONSOLE\] p (take|give) /g, '[CONSOLE] points $1 ').replace(/bruhfuncase giveCase/gi, 'lunarixcases give').replace(/bruhfuncase giveKey/gi, 'lunarixcases givekey')
  .replace(/spawnersmob(?: give)? %player_name% (\w+)( \d+)?/gi, (_, m, n) => `essentials:give %player_name% ${m.toLowerCase()}_spawner${n ?? ' 1'}`)
  .replace(/\[PLAYER\] (?:tshop|donshop)\b/g, '[OPEN] donshop:main').replace(/\[PLAYER\] donate\b/g, '[OPEN] menu:donate').replace(/\[PLAYER\] warps\b/g, '[OPEN] warps')
  .replace(/\[PLAYER\] (?:ewarp) /g, '[PLAYER] warp ').replace(/\[PLAYER\] ah\b/g, '[OPEN] bauc:home')
/** Commands that need plugins we do not have. */
const MISSING = /\[(?:CONSOLE|PLAYER|CHAT)\] (?:ei|givekit|kit|bruhfun\w*|bottleexp|skills|design|chargeshop|free|settings|bp|crafts|raids|profile|dm|ds|games|donshop_\w+|exp|kits|salary|ench|case)\b.*/gi

const menus = {}
for (const [k, f] of Object.entries(source)) { let s = commands(theme(read(f))); for (const [a, b] of Object.entries(RENAME)) s = s.replaceAll(a, b); menus[k] = s }
const idOf = s => /^id:\s*["']?([^\s"']+)/m.exec(s)?.[1]
const known = new Set([...Object.values(menus).map(idOf), 'bauc:home', 'bauc:vault', 'bauc:select_category', 'stash:znahar'])
/** A button that lacks a plugin must not take the payment either: it only says that it will come. */
const honest = s => s.replace(/^( *)commands:\n((?:\1(?: *-| {2,}).*(?:\n|$))+)/gm, (m, pad, list) => list.includes(SOON) ? `${pad}commands:\n${pad}  - '${SOON}'\n` : m)
const clean = s => honest(s.replace(MISSING, SOON).replace(/\[OPEN\] ([\w:.-]+)/gi, (m, id) => known.has(id) ? m : SOON).replace(/^(\s*-\s*)(["']?)(\[MESSAGE\] <#FF6600>\[⌛\].*?)(["']?)$/gm, (_, a, q, b) => `${a}'${b.replace(/['"]$/, '')}'`))

// Regular (no resource pack) looks. Icons: item key -> [material, slot].
const PANES = { b: { name: THEME.outer_name, lore: [], material: THEME.outer_material }, c: { name: THEME.inner_name, lore: [], material: THEME.inner_material } }
const HEAD = Object.fromEntries(readdirSync(join(bruh, 'BruhFunCase/Cases')).map(c => YAML.parse(read(join(bruh, 'BruhFunCase/Cases', c, 'Settings.yml')))).map(c => [c.id, c.icon.material]))
const PLAIN = {
  'menu:main': ['☀', 'Главное меню', { auction: ['chest_minecart', 11], shop: ['emerald', 13], donate: ['enchanted_golden_apple', 15], community: ['writable_book', 20], warps: ['compass', 22], crafts: ['crafting_table', 24], enchants: ['enchanted_book', 29], design: ['name_tag', 31], skills: ['diamond_sword', 33] }],
  warps: ['❖', 'Варпы сервера', { cases: ['chest', 11], shop: ['emerald', 12], mine: ['iron_pickaxe', 14], enchant: ['enchanting_table', 15], buyer: ['emerald_block', 20], fishing: ['fishing_rod', 21], palach: ['iron_axe', 23], stash: ['barrel', 24], pvp: ['diamond_sword', 30], casino: ['clock', 31], portal: ['obsidian', 32] }],
  rtp: ['❖', 'Случайная телепортация', { small: ['dirt_path', 11], big: ['grass_block', 13], nether: ['crimson_nylium', 15], copper: ['waxed_copper_bulb', 20], event: ['mycelium', 22], warden: ['sculk', 24], near_player: ['player_head', 30], near_base: ['campfire', 32] }],
  'shop:main': ['❖', 'Магазин', { auction: ['chest_minecart', 20], shop_server: ['barrel', 21], tokens: ['emerald', 22], buyer: ['gold_ingot', 23], charges: ['prismarine_crystals', 24] }],
  'else:pvp': ['⚔', 'PvP Арены', { arena: ['diamond_sword', 21], death: ['netherite_sword', 23] }],
  'case:main': ['★', 'Кейсы', Object.fromEntries([['donate_main', 'donate'], ['tokens'], ['money'], ['default'], ['resurses'], ['spheres'], ['talismans'], ['weapons'], ['armor'], ['tools'], ['eggs'], ['books'], ['skins'], ['trim']].map(([k, h = k], i) => [k, [HEAD[h], [11, 12, 13, 14, 15, 20, 21, 22, 23, 24, 29, 30, 32, 33][i]]]))],
}
const click = v => Object.fromEntries(Object.entries(v).filter(([k]) => /^on_/.test(k)))
const frame = () => [[0, 'b', '0,1,7,8,9,17,18,26,27,35,36,37,43,44'], [1, 'c', '38,39,40,41,42'], [2, 'c', '28,29,30,31,32,33,34'], [3, 'c', '19,20,21,22,23,24,25'], [4, 'c', '10,11,12,13,14,15,16'], [5, 'c', '2,3,4,5,6']].map(([tick, k, slots]) => ({ tick, opcodes: [{ set: `${k} ${slots}` }, { sound: 'minecraft:block.glass.place 1.0 1.0' }] }))
function plain(id, doc) {
  const [sign, title, icons] = PLAIN[id], items = { ...PANES }
  for (const [k, [material, slot]] of Object.entries(icons)) { const v = doc.items[k]; if (!v) { console.log('no item', k, 'in', id); continue } items[k] = { name: v.name ?? v.display_name, lore: v.lore ?? [], material, all_flags: true, ...click(v), slot } }
  const keys = Object.keys(items).filter(k => items[k].slot), slot = Object.fromEntries(keys.map(k => [k, items[k].slot])); for (const k of keys) delete items[k].slot
  const animation = [...frame(), { tick: 6, opcodes: [{ remove: '10,11,12,13,14,15,16,19,20,21,22,23,24,25,28,29,30,31,32,33,34' }] }, ...[7, 8, 9].map((tick, r) => ({ tick, opcodes: [...keys.filter(k => slot[k] >> 0 >= 9 * (r + 1) && slot[k] < 9 * (r + 2)).map(k => ({ set: `${k} ${slot[k]}` })), { sound: 'minecraft:block.glass.place 1.0 1.0' }] }))]
  return { provider: 'default', type: 'chest', size: 45, title: `<b><#FF0000>${sign}<#FF6600> ${title}`, items, animation }
}
// Anything else with a picture for a background: invisible paper buttons become coloured panes, the rest stays.
const TITLES = { 'menu:donate': 'Донат услуги', 'main:palach': 'Палач', 'shop:server': 'Магазин сервера', 'main:rg_help': 'Как приватить?', 'main:help': 'Помощь', 'main:darena': 'Арена смерти', 'donshop:special': 'Спец. предметы', 'auc_rent:home': 'Аренда слотов', 'auc_rent:select_currency': 'Выберите валюту', 'auc_rent:confirm': 'Подтверждение покупки' }
const COLOURS = ['orange', 'yellow', 'lime', 'light_blue', 'magenta', 'pink', 'cyan', 'purple', 'blue', 'green', 'brown', 'white']
const paneFor = (name, i) => /Отменить|Закрыть|✘/.test(name) ? 'red' : /Купить|Подтвердить/.test(name) ? 'lime' : COLOURS[i % COLOURS.length]
function simple(id, doc) {
  let i = 0; const strip = v => { if (!v || typeof v !== 'object') return v; const n = String(v.name ?? v.display_name ?? ''); if (/^paper$/i.test(v.material ?? '') && v.model_data) { const { model_data, ...rest } = v; return { ...rest, material: /Вернуться|Назад/.test(n) ? 'arrow' : /страница/i.test(n) ? 'spectral_arrow' : `${paneFor(n, i++)}_stained_glass_pane` } } return v }
  const items = Object.fromEntries(Object.entries(doc.items ?? {}).map(([k, v]) => [k, strip(v)])), first = Object.values(doc.items ?? {}).find(v => v?.name ?? v?.display_name)
  const title = TITLES[id] ?? (/^case:preview/.test(id) ? 'Содержимое кейса' : /^confirm|confirm_/.test(id) ? 'Подтверждение покупки' : String(first?.name ?? first?.display_name ?? 'Меню').replace(/<[^>]+>|&#?\w{1,6}|\[.\]|[❖●★]/g, '').trim())
  const { id: _, ...rest } = doc; return { ...rest, title: `<b><#FF0000>❖<#FF6600> ${title}`, items }
}

rmSync(join(out, 'BMenu/menu'), { recursive: true, force: true }); let pairs = 0, single = 0
for (const [k, raw] of Object.entries(menus)) {
  const s = clean(raw), id = idOf(s); if (!id) { save(`BMenu/menu/${k}.yml`, s); continue }
  if (!/font:/.test(/^title:.*$/m.exec(s)?.[0] ?? '')) { save(`BMenu/menu/${k}.yml`, s); single++; continue }
  let doc; try { doc = YAML.parse(s, { merge: true, uniqueKeys: false }) } catch (e) { console.log('yaml', k, e.message.split('\n')[0]); save(`BMenu/menu/${k}.yml`, s); continue }
  const name = k.split('/').pop(), dir = `BMenu/menu/${dirname(k)}`
  save(`${dir}/rp/${name}.yml`, s.replace(/^id:.*\n/m, '')); save(`${dir}/plain/${name}.yml`, yaml(PLAIN[id] ? plain(id, doc) : simple(id, doc)))
  save(`${dir}/${name}.yml`, yaml({ id, provider: 'bmenu:select', menus: { rp: { file: `./rp/${name}.yml` }, plain: { file: `./plain/${name}.yml` } }, selector: { '%lunarix_rp% == 1': 'rp', true: 'plain' } })); pairs++
}
const open = { menu: 'menu:main', warps: 'warps', shop: 'shop:main', donate: 'menu:donate', don: 'menu:donate', donshop: 'donshop:main', tshop: 'donshop:main', cases: 'case:main', case: 'case:main', palach: 'main:palach', znahar: 'stash:znahar', links: 'links' }
save('BMenu/menu/links.yml', read(join(root, 'build/plugins/BMenu/menu/links.yml')))
save('BMenu/config.yml', yaml({ 'hot-reload': false, open_commands: Object.fromEntries(Object.entries(open).map(([c, m]) => [c, { menu: m, permission: null }])) }))
console.log(`menus: ${pairs} with both looks, ${single} regular`)

// ---------------------------------------------------------------- the healer's menu (LunarixStash)
for (const [look, dir] of [['rp', 'rp'], ['plain', 'no-rp']]) {
  const s = theme(read(join(bruh, 'BruhFunStash/Guis', dir, 'Znahar.yml'))).replace(/^id:.*\n/m, '').replace(/^provider:.*$/m, 'provider: default').replace(/\[PLUGIN\] buy(?:now)? (\w+)/g, '[CONSOLE] stash buy %player_name% $1')
  save(`BMenu/menu/stash/${look}/znahar.yml`, s)
}
save('BMenu/menu/stash/znahar.yml', yaml({ id: 'stash:znahar', provider: 'bmenu:select', menus: { rp: { file: './rp/znahar.yml' }, plain: { file: './plain/znahar.yml' } }, selector: { '%lunarix_rp% == 1': 'rp', true: 'plain' } }))

// ---------------------------------------------------------------- tab and scoreboard
const tab = YAML.parse(theme(read(join(bruh, 'TAB/config.yml')))), own = YAML.parse(read(join(root, 'build/plugins/TAB/config.yml'))), look = tab['header-footer'].designs['anarchy-theme-1'], board = tab.scoreboard.scoreboards['scoreboard-colorful']
const { 'display-condition': _, ...bare } = look
own['header-footer'] = { enabled: true, designs: { default: { header: bare.header, footer: bare.footer } } }
own.scoreboard = { ...own.scoreboard, enabled: true, 'toggle-command': '/sb', 'remember-toggle-choice': true, scoreboards: { anarchy: { title: board.title, lines: board.lines.map(l => l.replace(/\s*\n\s*/g, ' ').replace('%bruhfundesign_colored_prefix%', '%luckperms_prefix%').replace('%playerpoints_points_formatted%', '%playerpoints_points_formatted%')) } } }
own['belowname-objective'] = { ...own['belowname-objective'], title: tab['belowname-objective'].title, value: '%health%', 'fancy-value': '&f%health%', 'fancy-value-default': 'NPC' }
save('TAB/config.yml', yaml(own))
const anim = YAML.parse(theme(read(join(bruh, 'TAB/animations.yml')))); save('TAB/animations.yml', yaml(Object.fromEntries(Object.entries(anim).filter(([k]) => /^theme1_/.test(k)))))

// ---------------------------------------------------------------- holograms
for (const n of ['pr2', 'pr3', 'pr4', 'pr7', 'pr10', 'priv25', 'hologram_priv', 'links', 'welcome']) save(`DecentHolograms/holograms/${n}.yml`, theme(read(join(bruh, `DecentHolograms/holograms/${n}.yml`))).replace(/bruhfunmenu/g, 'bmenu').replace(/<#FFFFFF>/gi, '&f'))
save('DecentHolograms/holograms/rtp.yml', theme(read(join(bruh, 'DecentHolograms/holograms/rtphi.yml'))))
for (const n of ['animation_welcome', 'animation_welcome2']) save(`DecentHolograms/animations/${n}.yml`, theme(read(join(bruh, `DecentHolograms/animations/${n}.yml`))))

// ---------------------------------------------------------------- auction: official BAuctionV2 defaults + BruhStudio's resource pack look
const auc = f => read(join(official, f)), ftAuc = join(bruh, 'BruhFunAuction')
const GLYPHS = { any: '2z2', ...Object.fromEntries('blocks other_resources spawners_and_eggs tools edible talismans weapons potions donat_items armor books brewing resources grief'.split(' ').map((c, i) => [c, `1${'HIJKLMNOPQRSTU'[i]}3z2`])) }
const PAGES = '5</font>   <font:minecraft:title_6><gold>{current_page}<gray>/<gold>{max_page}'
const AUC_TITLES = { home: `<font:minecraft:auction><white>0A<lang:bauctionv2.categories.{current_category_id}.glyph>D${PAGES}`, vault: `<font:minecraft:auction><white>0A2z2E${PAGES}`, confirm: '<font:minecraft:auction><white>0u1t2z2y</font>' }
const aucCommands = s => commands(theme(s)).replace(/%bauc_/g, '%bauctionv2_').replace(/lang:bruhfunauction\./g, 'lang:bauctionv2.').replace(/^\s*- '\{item_lore\}'\n/gm, '')
  .replace(/^(\s*)- '\[open_buy_menu\]'$/gm, "$1- open:\n$1    menu: 'bauc:confirm'\n$1    on_accept_command: '[buy_lot]'").replace(/'\[quick_buy\]'/g, "buy_lot: ''").replace(/'\[resell\]'/g, "resell: ''")
  .replace(/'\[open_container_preview\]'/g, "open: 'bauc:container_view'").replace(/'\[open_seller_lots\]'/g, "'[player] ah {seller_name}'")
for (const f of walk(join(official, 'menu')).map(f => relative(join(official, 'menu'), f).replace(/\\/g, '/'))) {
  const s = auc(`menu/${f}`), id = idOf(s), key = f.replace('.yml', ''), rpFile = { home: 'rp/home', vault: 'rp/vault', confirm: 'rp/confirm', select_category: 'rp/select_category', 'rent/rent': 'rp/rent/rent' }[key]
  if (f === 'lots_items.yml') { save('BMenu/menu/bauc/plain/lots_items.yml', s); save('BMenu/menu/bauc/lots_items.yml', s); save('BMenu/menu/bauc/rp/lots_items.yml', aucCommands(read(join(ftAuc, 'menu/rp/lots_items.yml')))); continue }
  if (!rpFile) { save(`BMenu/menu/bauc/${f}`, s); continue }
  const name = key.split('/').pop(), dir = `BMenu/menu/bauc${key.includes('/') ? '/rent' : ''}`
  let rp = aucCommands(read(join(ftAuc, `menu/${rpFile}.yml`))).replace(/^id:.*\n/m, '').replace(/^(?:caption|search_caption|search_line|player_lots_line|title_center|cursor_after\w*|page_\w+|search_max_width|char_width_default):.*\n/gm, '').replace(/^char_widths:\n(?: .*\n)+/m, '')
  if (AUC_TITLES[key]) rp = rp.replace(/^title:.*$/m, `title: '${AUC_TITLES[key]}'`)
  save(`${dir}/rp/${name}.yml`, rp); save(`${dir}/plain/${name}.yml`, s.replace(/^id:.*\n/m, ''))
  save(`${dir}/${name}.yml`, yaml({ id, provider: 'bmenu:select', menus: { rp: { file: `./rp/${name}.yml` }, plain: { file: `./plain/${name}.yml` } }, selector: { '%lunarix_rp% == 1': 'rp', true: 'plain' } }))
}
save('BAuctionV2/lang.yml', auc('lang.yml').replace(/^ru_RU:\n/, m => m + Object.entries(GLYPHS).map(([c, g]) => `  categories.${c}.glyph: '${g}'\n`).join('')))
const SLOTS = { default: 3, baron: 6, strazh: 7, hero: 8, aspid: 9, squid: 10, glava: 11, elite: 12, titan: 13, princ: 14, knyaz: 15, gercog: 15 }
save('BAuctionV2/config.yml', auc('config.yml').replace(/ {4}- 3 bauc\.default\n(?: {4}- \d+ .*\n)*/, Object.entries(SLOTS).map(([g, n]) => `    - ${n} group.${g}\n`).join('')).replace(/bauc\.search\.knyaz/, 'group.knyaz')
  .replace(/url: "wss:[^"]*"/, 'url: "ws://127.0.0.1:1" # просмотр логов через чужой сайт отключён'))
const ours = YAML.parse(theme(read(join(ftAuc, 'messages.yml')))), base = YAML.parse(auc('messages.yml')), holes = s => new Set(JSON.stringify(s).match(/\{\w+\}/g) ?? [])
for (const k of Object.keys(base)) {
  if (!ours[k] || k === 'ah_help' || k === 'outdated_plugin') continue
  const s = JSON.parse(JSON.stringify(ours[k]).replaceAll('{item_type}{count_suffix}', holes(base[k]).has('{count}') ? '{item_name} x{count}' : '{item_name}').replaceAll('{item_type}', '{item_name}'))
  if ([...holes(s)].every(h => holes(base[k]).has(h))) base[k] = s
}
save('BAuctionV2/messages.yml', yaml(base))

// ---------------------------------------------------------------- ranks in the tab, EssentialsX without its own delay
const RANKS = { default: ['Игрок', '30FF00'], baron: ['Барон', '5BFCE3'], strazh: ['Страж', 'CCFC00'], hero: ['Герой', '00FC65'], aspid: ['Аспид', '00C0EF'], squid: ['Сквид', '00EFE7'], glava: ['Глава', 'EF7000'], elite: ['Элита', 'C000EF'], titan: ['Титан', 'EF3F00'], princ: ['Принц', 'FC1E00'], knyaz: ['Князь', 'FC0000'], gercog: ['Герцог', 'EA0000'],
  media: ['Медиа', 'FF0000'], stajer: ['Стажёр', 'FFFF55'], curator: ['Куратор', 'DBCDF0'], admin: ['Админ', 'F81212'], tehadm: ['Тех.Админ', '734DD9'], vlad: ['Владелец', 'FF0000'] }
const mark = ([name, c]) => `&f[&#${c}${name}&f] &f`
save('TAB/groups.yml', yaml({ ...Object.fromEntries(Object.entries(RANKS).map(([g, r]) => [g, { tabprefix: mark(r), tagprefix: mark(r) }])), _DEFAULT_: { tabprefix: mark(RANKS.default), tagprefix: mark(RANKS.default), customtabname: '%player%' } }))
const ess = read(join(root, 'build/plugins/Essentials/config.yml')).replace(/^teleport-delay: .*$/m, 'teleport-delay: 0').replace(/^teleport-cooldown: .*$/m, 'teleport-cooldown: 0'); save('Essentials/config.yml', ess)

// ---------------------------------------------------------------- stash loot and descriptions (FakeDev)
const fake = join(root, 'src/plugins'), cache = YAML.parse(read(join(fake, 'FakeStash/cache.yml'))).stashes, texts = YAML.parse(read(join(fake, 'FakeStash/config.yml'))).visuals.descriptions
save('LunarixStash/loot.yml', yaml(Object.fromEntries(Object.entries(cache).map(([id, s]) => [id, { description: texts[id].map(l => l.replace(/\s*\n\s*/g, ' ')), contents: s.contents }]))))

// ---------------------------------------------------------------- cases: looks from BruhStudio, prizes from FakeDev (they need no foreign plugins)
const KITS = { c_weapons_npickaxe: 'netherite_pickaxe[enchantments={efficiency:6,fortune:3,unbreaking:4,mending:1}]', c_default_npickaxe1: 'netherite_pickaxe[enchantments={efficiency:5,unbreaking:3}]', c_default_netherite_sword: 'netherite_sword[enchantments={sharpness:5,unbreaking:3}]' }
let dropped = 0
function reward(line) {
  if (!/^\[CONSOLE\]/.test(line)) return theme(line)
  let c = line.replace('[CONSOLE] ', '').replace(/\s+/g, ' ').trim(), m
  if ((m = /^bettertalismans give \S+ (\w+)/.exec(c))) c = talismans[m[1]] && `lunarix give talisman-${m[1]} %player_name% 1`
  else if ((m = /^itemkeeper give (\w+)/.exec(c)) && KITS[m[1]]) c = `minecraft:give %player_name% ${KITS[m[1]]} 1`
  else if ((m = /^stash givekey \S+ (\w+) (\d+)/.exec(c))) c = `stash givekey %player_name% trial ${m[2]}`
  else if (/^(ik|ftraps|itemkeeper|bettertalismans) /.test(c)) c = null
  return c ? `[CONSOLE] ${c}` : null
}
const CASES = { trims: 'trim', oruj: 'weapons', weapons: 'tools', free: 'freedonate', ress: 'resurses' }, bruhCase = join(bruh, 'BruhFunCase'), looksOf = Object.fromEntries(readdirSync(join(bruhCase, 'Cases')).map(c => YAML.parse(theme(read(join(bruhCase, 'Cases', c, 'Settings.yml'))))).map(c => [c.id, c]))
for (const [id, list] of Object.entries(YAML.parse(read(join(fake, 'BCases/prizes.yml'))).prizes)) {
  const look = looksOf[CASES[id] ?? id], prizes = list.map(p => ({ ...p, display_name: theme(p.display_name), give_commands: p.give_commands.map(reward) })).filter(p => p.give_commands.every(Boolean) || (dropped++, false))
  if (!look || !prizes.length) { console.log('case skipped:', id, look ? 'no usable prizes' : 'no look'); continue }
  save(`LunarixCases/cases/${look.id}.yml`, yaml({ id: look.id, name: look.name, icon: look.icon.material, key: { ...look.key, lore: look.key.lore }, prizes }))
}
console.log('prizes dropped because they need foreign plugins:', dropped)
for (const f of readdirSync(join(bruhCase, 'Animations'))) save(`LunarixCases/animations/${f.toLowerCase()}`, theme(read(join(bruhCase, 'Animations', f))))
save('LunarixCases/bossbar.yml', theme(read(join(bruhCase, 'Bossbar.yml'))))
for (const [look, dir] of [['rp', 'rp'], ['plain', 'no-rp']]) {
  const g = YAML.parse(commands(theme(read(join(bruhCase, 'Gui', dir, 'MainGui.yml'))))), t = g['crate-template']; t.lore = t.lore.flatMap(l => l === '{take_hint}' ? t['take-hint'] : [l]); delete t['take-hint']; delete t.on_left_click; delete t.on_right_click
  save(`LunarixCases/gui/${look}.yml`, yaml(g))
}

// ---------------------------------------------------------------- buyer: BruhStudio's menus on BMenu, numbers from LunarixBuyer
const bruhBuyer = join(bruh, 'BruhFunBuyer'), CATEGORY = { farmer: 'farmer', food: 'eat', meat: 'meat', miner: 'resources', jewelry: 'jewelry', undead: 'loot' }
save('LunarixBuyer/prices.yml', yaml({ categories: YAML.parse(read(join(bruhBuyer, 'categories.yml'))).categories, levels: YAML.parse(read(join(bruhBuyer, 'levels.yml'))) }))
const REFRESH = /^(\s*)- (["']?)\[PLAYER\] buyer act (sell|amount|auto|mode|hotsell|hotamount)( \w+)?\2$/gm
const HOT = i => ({ name: `<#FF0000>[$] <#FF6600>%lunarixbuyer_name_hot${i}%`, lore: [' <#FF6600>➥ Нажмите<#FFFFE6>, чтобы продать', '', `<#FF6600>⛁ <#FFFFE6>Цена за <#FF6600>%lunarixbuyer_min_hot${i}% шт<#FFFFE6>: <st><#FF0000>%lunarixbuyer_usual_hot${i}%</st> <#00FF00>%lunarixbuyer_price_hot${i}%`, '', '<#FF6600>[ПКМ] <#FFFFE6>сменить количество', ...[0, 1, 2, 3].map(n => `%lunarixbuyer_opt${n}_hot${i}%`), '', `<#FF6600>● <#FFFFE6>Лимит: <#FFFF00>%lunarixbuyer_left_hot${i}%`],
  material: `%lunarixbuyer_material_hot${i}%`, all_flags: true, on_left_click: { commands: [`[PLAYER] buyer act hotsell ${i}`, '[REFRESH]'] }, on_right_click: { commands: [`[PLAYER] buyer act hotamount ${i}`, '[REFRESH]'] } })
for (const f of readdirSync(join(bruhBuyer, 'Guis/rp'))) {
  const key = f.replace('.yml', ''), id = { 'category-selector': 'main', 'hot-items': 'hot' }[key] ?? key, category = CATEGORY[key]
  for (const [look, dir] of [['rp', 'rp'], ['plain', 'no-rp']]) {
    let s = theme(read(join(bruhBuyer, 'Guis', dir, f))).replace(/^id:.*\n/m, '').replace(/^provider:.*$/m, 'provider: default')
      .replace(/\{(level|stacks|maxstacks|boost)\}/g, (_, k) => category ? `%lunarixbuyer_${k}_${category}%` : '').replace(/\{upgradetype\}/g, '%lunarixbuyer_mode%').replace(/\{(mode[12]|hotcount|hottimer)\}/g, '%lunarixbuyer_$1%').replace(/\{((?:name|min|price|auto|opt\d|tail\d)_[A-Z0-9_]+)\}/g, '%lunarixbuyer_$1%')
      .replace(REFRESH, (m, pad) => `${m}\n${pad}- '[REFRESH]'`)
    if (id === 'hot') { const doc = YAML.parse(s); for (const i of [0, 1, 2]) doc.items[`hot${i}`] = look === 'rp' ? { slot: 12 + i, ...HOT(i) } : HOT(i); if (look === 'plain') doc.animation.push({ tick: 2, opcodes: [0, 1, 2].map(i => ({ set: `hot${i} ${12 + i}` })) }); s = yaml(doc) }
    save(`BMenu/menu/buyer/${look}/${id}.yml`, s)
  }
  save(`BMenu/menu/buyer/${id}.yml`, yaml({ id: `buyer:${id}`, provider: 'bmenu:select', menus: { rp: { file: `./rp/${id}.yml` }, plain: { file: `./plain/${id}.yml` } }, selector: { '%lunarix_rp% == 1': 'rp', true: 'plain' } }))
}
// ---------------------------------------------------------------- clans: every item in both looks, one section per state, so the plugin only picks a section
const bruhClan = join(bruh, 'BruhFunClan'), clanYaml = f => YAML.parse(theme(read(join(bruhClan, f))).replace(/<\/(?:gray|green|red|gold|yellow|white)>/g, '').replace(/чарджей/g, 'снежинок').replace(/🪣/gu, '⛨').replace(/FunTime\.\w+/g, 'lunarix.one'))
const cf = clanYaml('ClanFeatures.yml'), cm = clanYaml('ClanMenus.yml'), cl = clanYaml('Lang.yml'), cs = clanYaml('ClanSettings.yml'), cg = clanYaml('menu/GlowGlobalMenu.yml'), pick = clanYaml('menu/GlowMemberSelectorMenu.yml')
const CLAN_ICONS = { 1: 'red_stained_glass_pane', 371: 'arrow', 372: 'red_bed', 374: 'diamond_sword', 375: 'book', 376: 'experience_bottle', 377: 'iron_bars', 378: 'gold_ingot', 379: 'player_head', 381: 'barrier', 382: 'name_tag', 384: 'chest', 385: 'writable_book', 388: 'gold_block', 389: 'copper_block', 391: 'ender_eye', 392: 'iron_block', 394: 'gray_stained_glass_pane', 395: 'yellow_stained_glass_pane', 414: 'lime_dye', 415: 'spectral_arrow', 416: 'spectral_arrow', 417: 'gray_dye', 451: 'nether_star' }
const list = l => l == null ? [] : [l].flat()
function clanGui(rp) {
  const icon = (cmd, material = 'paper') => rp ? { material, model_data: cmd } : { material: material === 'paper' ? CLAN_ICONS[cmd] : material === 'leather_horse_armor' ? 'leather_chestplate' : material }
  const item = ({ cmd, material, slot, name, lore }, more = {}) => ({ ...(slot != null && { slot }), ...(cmd ? icon(cmd, material) : { material }), name, lore: list(lore), all_flags: true, ...more })
  const quest = q => ({ quest: item(q, { lore: [...q['lore-head'], '{loot}'] }), deliver: item(q, { lore: [q['lore-click'], ...q['lore-head'], '{loot}', ...q['lore-deliver']] }), done: item(q, { lore: [...q['lore-head'], '{loot}', ...q['lore-done']], glow: true }) })
  const { main: m, member: b, levels: l, perms: r } = cm, t = m.top, info = { ...m.info, lore: m.info.lore.slice(0, m.info.lore.findLastIndex(x => x === '')) }, sword = item(m.armor)
  const names = { main: 'Клан: {name}', members: 'Участники клана', member: '{name}', levels: 'Уровень клана', homes: 'Точки баз', errands: 'Задания клана', challenges: 'Испытания', storage: 'Хранилище', top: 'Топ кланов', glow: 'Окраска брони', 'glow-member': 'Цвет: {name}', pick: 'Выберите участника', perms: 'Настройка прав игрока' }
  const titles = rp ? { ...cm.titles, pick: cm.titles.members } : { ...Object.fromEntries(Object.entries(names).flatMap(([k, n]) => (k === 'levels' ? [1, 2, 3] : k === 'perms' ? [1, 2, 3, 4] : ['']).map(p => [p ? `${k}-${p}` : k, `<b><#FF0000>⛨<#FF6600> ${n}`]))), ...Object.fromEntries(Object.entries(cm.titles).filter(([k]) => /confirm/.test(k))) }
  return {
    titles, 'title-shift': { ...cm['title-shift'].overrides, base: cm['title-shift'].base, 'per-char': cm['title-shift']['per-char'] }, frame: rp ? '' : '0-8,9,17,18,26,27,35,36,44,45-53',
    common: { filler: item(cm.common.filler), back: item({ slot: 49, ...cm.common.back }), accept: item(cm.common['confirm-accept']), neutral: item(cm.common['confirm-neutral']), deny: item(cm.common['confirm-deny']) },
    main: { info: item(info), members: item(m.members), levels: item(m.levels), top: item({ ...t, lore: t.lore }), 'next-place': t['next-place-line'], homes: item(m.homes), errands: item(m.errands), 'armor-locked': { ...sword, lore: m.armor['lore-locked'] }, 'armor-open': { ...sword, lore: m.armor['lore-open'] }, challenges: item(m.challenges), storage: item(m.storage) },
    pvp: { enabled: m['pvp-on'], disabled: m['pvp-off'] },
    top: { ...Object.fromEntries([1, 2, 3, 4].map(n => [`entry-${n}`, item({ ...cm.top.entry, cmd: cm.top.cmd[Math.min(n, 3)], name: cm.top.entry.name.replace('{color}', cf.top['place-colors'][n - 1]) })])), shown: item({ ...cm.top.toggle, lore: cm.top.toggle['lore-visible'] }), hidden: item({ ...cm.top.toggle, lore: cm.top.toggle['lore-hidden'] }) },
    members: { head: item(cm.members.head), 'owner-line': cm.members.head['owner-line'], next: item({ ...l.next, name: '<#FF6600>[→] <#FFFF00>Следующая страница' }), prev: item({ ...l.prev, name: '<#FF6600>[←] <#FFFF00>Предыдущая страница' }) },
    pick: { head: item({ ...cm.members.head, name: pick['player-item'].name.replace('%player_name%', '{player}'), lore: pick['player-item'].lore }) },
    member: { head: item(b.head), 'right-line': b.head['right-line'], rights: b.head.rights, 'color-locked': item({ ...b.color, lore: b.color['lore-locked'] }), 'color-open': item({ ...b.color, lore: b.color['lore-open'] }), perms: item(b.perms), kick: item(b.kick) },
    levels: { info: item(l.info), next: item(l.next), prev: item(l.prev), done: item({ ...icon(1), name: l['level-name-done'] }, rp ? {} : { material: 'lime_stained_glass_pane' }), closest: item({ cmd: l['level-cmd-next'], material: 'paper', name: l['level-name'] }), locked: item({ cmd: l['level-cmd'], material: 'paper', name: l['level-name'] }), lines: l.lines, 'color-names': l['color-names'] },
    homes: { home: item(cm.homes.home), free: item(rp ? cm.homes.free : { ...cm.homes.free, cmd: null, material: 'white_bed' }), closed: item(cm.homes.closed) },
    errands: { info: item(cm.errands.info), ...quest(cm.errands.quest) }, challenges: { info: item(cm.challenges.info), ...quest(cm.challenges.quest) },
    loot: '  <#FF0000>●<#FFFFE6> <lang:item.minecraft.{item}> <#FFFF00>x{amount}', snow: '  <#FF0000>●<#FFFFE6> Снежинки по вкладу: <#FFFF00>{amount}',
    storage: { locked: item(cm.storage.locked), rent: item(cm.storage.rent) },
    perms: { enabled: item({ ...r.toggle, lore: list(r.toggle.lore).map(x => x.replace('{status}', r['status-on'])) }), disabled: item({ ...r.toggle, cmd: r['cmd-off'], lore: list(r.toggle.lore).map(x => x.replace('{status}', r['status-off'])) }), next: item(r.next), prev: item(r.prev) },
    glow: { enabled: item({ slot: 11, ...cg['glow-switcher'].enabled, material: 'lime_dye' }), disabled: item({ slot: 11, ...cg['glow-switcher'].disabled, material: 'red_dye' }), reset: item({ slot: 13, ...cg['inventory-items'].D, cmd: 3, material: 'leather_horse_armor' }), members: item({ slot: 15, ...cg['inventory-items'].S, material: 'paper' }), color: item({ cmd: 3, material: 'leather_horse_armor', name: cg['color-icon-name'].base, lore: cg['color-icon-lore'].base }), chosen: item({ cmd: 3, material: 'leather_horse_armor', name: cg['color-icon-name'].selected, lore: cg['color-icon-lore'].selected }, { glow: true }) },
  }
}
for (const look of ['rp', 'plain']) save(`LunarixClans/gui/${look}.yml`, yaml(clanGui(look === 'rp')))
const clanLang = cl.command.clan, quests = q => ({ count: q.count, slots: q.slots.join(','), exp: q['exp-reward'], pool: q.pool }), hexOf = c => [c.r, c.g, c.b].map(v => v.toString(16).padStart(2, '0')).join('').toUpperCase()
save('LunarixClans/config.yml', yaml({
  'cooldown-ms': +cf['cooldown-ms'], 'date-format': cf['date-format'], 'anarchy-name': 'Анархия-1', 'world-names': cf['world-names'], create: { price: 10000, 'min-length': 3 }, 'default-rights': ['CHECK_BALANCE', 'DEPOSIT_MONEY'],
  roles: { leader: cl.clan.prefix['default-owner-value'], member: cl.clan.prefix['default-value'] }, sounds: { click: 'UI_BUTTON_CLICK', 'level-up': 'ENTITY_PLAYER_LEVELUP' },
  slots: { top: cf.top.slots.join(','), members: cf.members.slots.join(','), homes: cf.home.slots.join(','), levels: cf.levels.slots.join(','), perms: cm.perms.slots.join(','), storage: cf.storage.cells.join(','), rent: cf.storage['rent-slots'].join(','), glow: '19-25,28-34' },
  bar: { length: +cf.levels['bar-length'], filled: cf.levels['bar-filled'], empty: cf.levels['bar-empty'], suffix: cf.levels['bar-suffix'] }, 'booster-hours': +cf.levels['booster-hours'],
  rent: { price: +cf.storage['rent-price-tokens'], hours: +cf.storage['rent-hours'] }, 'banned-in-storage': ['SHULKER_BOX', 'BUNDLE'], errands: quests(cf.errands), challenges: { ...quests(cf.challenges), snowflakes: +cf.challenges['charges-total'], 'replace-hours': +cf.challenges['replace-hours'] },
  glow: { default: 'FFFFFF', colours: Object.values(cg.colors).map(hexOf) } }))
save('LunarixClans/levels.yml', yaml({ order: cs['color-order'], levels: Object.fromEntries(Object.entries(cs.settings).map(([n, { message, ...s }]) => [n, s])) }))
save('LunarixClans/lang.yml', yaml({ ...clanLang, chat: cl.command['clan-chat'], invitation: { ...cl.invite, full: cl['clan-admin'].invite['max-members'] }, storage: { ...clanLang.storage, banned: cl.menu.storage['cant-use-this-item'] }, messages: { ...cf.messages, 'no-tokens': cl.menu['buy-lvl']['not-enough-money'] }, help: cf.help, info: cf.info, history: cf.history }))

// ---------------------------------------------------------------- events: BruhStudio's own settings files with our colours, one common config, and the loot
const bruhEvents = join(bruh, 'BruhFunEvents'), evText = f => theme(read(join(bruhEvents, f))).replace(/FunEvents/g, 'LunarixWorld').replace(/5 минуты/g, '5 минут'), evYaml = f => YAML.parse(evText(f), { uniqueKeys: false })
const MAIN = ['Deathchest', 'Meteorite', 'Beacon', 'Volcano', 'Geyser', 'Adrez', 'Cemetery'], MINI = ['Mystic', 'Beacon', 'Airdrop', 'Altar']
const drop = (o, ...keys) => { for (const k of keys) delete o[k]; return o }, HEALTH = '<#ffff00>{MobHealth}<gray>/<#FF0000>{MobMaxHealth}'
const TUNE = {
  Deathchest(s) { s.Locations = evYaml('Events-Main/Deathchest/Locations.yml').Locations },
  Adrez(s) { s.MobLocations = evYaml('Events-Main/Adrez/MobLocations.yml'); Object.assign(s['Reward-targets'].easy, { Chance: 15, Loot: 'solid' }); Object.assign(s['Reward-targets'].hard, { Chance: 40, Loot: 'elite' }) },
  Cemetery(s) { s.Settings.toggle = true; Object.assign(s.Cemetery.Mobs, { Types: ['ZOMBIE', 'SKELETON', 'HUSK'], Name: `<#9B5DE5>Неупокоенный ${HEALTH}`, 'Elite-Type': 'WITHER_SKELETON', 'Elite-Health': 120, 'Elite-Name': `<#FF6600>Хранитель склепа ${HEALTH}` }); s.Cemetery.Flowers.Amount = 60 },
}
for (const e of MAIN) {
  const s = drop(evYaml(`Events-Main/${e}/Settings.yml`), 'SoulItem')
  if (s.Generator) drop(s.Generator, 'flags', 'banned-blocks', 'schem', 'check-floor', 'check-air', 'HologramBlock', 'UpBlock')
  if (s.Generation) drop(s.Generation, 'flags', 'banned-blocks')
  TUNE[e]?.(s); save(`LunarixEvents/main/${e.toLowerCase()}.yml`, yaml(s))
}
// The world of the massacre: calm around the portal, a fight further on
const zone = (min, max, priority, flags) => ({ min, max, members: {}, owners: {}, flags: { ...flags, 'deny-message': '§4[❌] §fВы не можете сделать это здесь!' }, type: 'cuboid', priority }), DENY = names => Object.fromEntries(names.split(' ').map(n => [n, 'deny']))
save('WorldGuard/worlds/event/regions.yml', yaml({ regions: {
  safe: zone({ x: -350, y: -64, z: -350 }, { x: 350, y: 319, z: 350 }, 0, { ...DENY('build block-break block-place use interact chest-access pvp fall-damage enderpearl chorus-fruit-teleport sleep tnt other-explosion creeper-explosion ghast-fireball lighter lava-fire lava-flow water-flow fire-spread enderman-grief ice-melt leaf-decay vehicle-place breeze-charge-explosion'), 'weather-lock': 'clear', 'time-lock': '18000', 'blocked-cmds': ['/sethome', '/setwarp'] }),
  unsafe: zone({ x: -117, y: 34, z: 97 }, { x: 120, y: 60, z: 224 }, 1, { pvp: 'allow', enderpearl: 'allow' }),
} }))
// Father Frost comes from the second build, whose files have other names for the same things
const frost = YAML.parse(theme(read(join(root, 'src/plugins/FakeEvents/santa/settings.yml'))).replace(/\{inventory\}/g, '{loot}')), sound = o => `${o.sound} ${o.volume} ${o.pitch}`, trail = frost.settings.particles.item
save('LunarixEvents/main/santa.yml', yaml({
  Settings: { toggle: true, name: frost.name, nameGui: frost.name, radius: frost.bossbar.radius, EventGpsWork: true, EventRtpWork: true }, Bossbar: frost.bossbar, 'Spawn-Sound': { toggle: true, sound: sound(frost['spawn-sound']) },
  Generation: { Random: { World: 'world', Radius: frost.generator.radius, MinY: frost.generator.minY, MaxY: frost.generator.maxY } }, Generator: { 'banned-biomes': frost.generator['banned-biomes'] },
  Hologram: frost.hologram, Message: frost.message, Time: frost.time, Command: evYaml('Events-Main/Meteorite/Settings.yml').Command,
  settings: { particles: { item: { time: trail.duration, particle: trail.particle, amount: trail.amount } }, sound: { item: sound(frost.settings.sound.item) }, item: { period: frost.settings.item.period, dispersion: frost.settings.item.dispersion } },
  Present: { chance: frost.settings.present.chance, textures: frost.settings.present.textures.map(url => Buffer.from(JSON.stringify({ textures: { SKIN: { url } } })).toString('base64')), item: { Name: frost.settings.present.name, Lore: [...frost.settings.present.lore, '<#FF6600>➥ Нажмите<#FFFFE6>, чтобы открыть'] } },
}))
for (const e of MINI) {
  const s = evYaml(`Events-Mini/${e}/Settings.yml`)
  if (e === 'Beacon') s.Item = { Material: 'beacon', Glow: true, Name: '<gradient:#FF0000:#FF9800>[★] Загадочный маяк</gradient>', Lore: ['<#FF9800>➥ Установите<#FFFFE6>, и маяк будет', '<#FFFFE6>раздавать <#FFFF00>Монеты<#FFFFE6> игрокам', '<#FFFFE6>поблизости. Чем ближе, тем больше.', '', '<#FF9800>⚠ <#FFFFE6>Пирамида не требуется!'] }
  save(`LunarixEvents/mini/${e.toLowerCase()}.yml`, yaml(s))
}
const es = evYaml('Settings.yml'), em = evYaml('Messages.yml'), ec = evYaml('Command.yml'), mask = evYaml('FakeInventory.yml')['Secret-Settings']
save('LunarixEvents/config.yml', yaml({
  'auto-start': { enabled: true, zone: es.AutoStart.Timezone, times: es.AutoStart.Times.map(t => typeof t === 'number' ? `${String(t / 60 | 0).padStart(2, '0')}:${String(t % 60).padStart(2, '0')}` : t).join(' '), 'vote-chance': es.AutoStart.ModeChance.Vote, 'min-online': 1 },
  chest: { size: es.ChestSettings.Size, min: es.ChestSettings.MinItems, max: es.ChestSettings.MaxItems, 'take-delay-ticks': es.ChestSettings.TakeDelayTicks, 'fill-per-tick': es.ChestSettings.FillPerStep, sounds: es.ChestSettings.Sounds, mask: { types: mask.Types, names: mask.Names, style: '<#FF6600>[?] <#FFFFE6>' } },
  rarities: Object.fromEntries(Object.entries(es.Rarities).filter(([k]) => k !== 'none').map(([k, r]) => [k, { name: r.Name, weight: r.Weight ?? 0, stars: r.Stars ?? '' }])),
  vote: { seconds: es.Vote.Duration, order: em.Vote.Results.Order.map(x => x.toLowerCase()), messages: { started: em.Vote.Started, none: em.Vote.Started && em.Vote.Not, header: em.Vote.Results.Header, line: em.Vote.Results.Line }, 'voted-yes': es.Placeholders.VoteStatus.yes, closed: '<#8C8C8C>Сейчас недоступен', 'color-yes': es.Placeholders.VoteColor.yes, 'color-no': es.Placeholders.VoteColor.no },
  usage: ec.Usage, 'usage-admin': ['<#FF6600>/event start <ивент> [уровень лута] <#FFFFE6>— запустить', '<#FF6600>/event startvote <#FFFFE6>— голосование', '<#FF6600>/event skip <#FFFFE6>— к следующему этапу', '<#FF6600>/event stop <#FFFFE6>— закончить всё', '<#FF6600>/event give <mystic|beacon|airdrop|altar> <игрок> [кол-во] [уровень лута] <#FFFFE6>— призывной ивент', '<#FF6600>/event reload <#FFFFE6>— перечитать настройки'],
  flags: Object.fromEntries(Object.entries(evYaml('Events-Main/Meteorite/Settings.yml').Generator.flags).filter(([k]) => !/bruhfun/.test(k))),
  mini: { 'bad-place': '<#FF0000>[!] <white>Здесь нельзя: нужно ровное свободное место подальше от приватов и других ивентов.' }, 'massacre-no-commands': '<#FF0000>[✘] <#FFFFE6>Во время <#FFFF00>резни<#FFFFE6> эта команда недоступна.', delay: { header: ec.Delay.Header, none: ec.Delay['No-MainEvents'] }, gps: { none: ec.Gps.Message['no-events'], selected: ec.Gps.Message.selected, arrow: '<#FF6600>{arrow} <#FFFFE6>До цели: <#FFFF00>{distance} м', arrived: '<#00FF00>[✔] <#FFFFE6>Вы на месте!', off: '<#FF6600>[Ивенты] <#FFFFE6>GPS выключен.' },
}))
save('BMenu/menu/event/vote.yml', evText('Guis/no-rp/VoteGui.yml').replace(/^id:.*$/m, 'id: event:vote').replace(/^provider:.*$/m, 'provider: default').replace(/\[PLUGIN\] Vote Main(\w+)/g, (_, e) => `[PLAYER] event vote ${e.toLowerCase()}`).replace(/\{timer\}/g, '%lunarixevents_votetimer%')
  .replace(/^ {2}(geyser|volcano|beacon|meteorite|deathchest|adrez):\n(?: {4}.*\n)+/gm, (s, e) => s.replace(/\{VoteColor\}/g, `%lunarixevents_votecolor_${e}%`).replace(/\{votes\}/g, `%lunarixevents_votes_${e}%`).replace(/\{vote_status\}/g, `%lunarixevents_votestatus_${e}%`)).replace(/material: ''/, 'material: red_stained_glass_pane').replace(/^(\s*)- ('\[PLAYER\] event vote \w+')$/gm, "$1- $2\n$1- '[REFRESH]'"))

/** Reads the NBT of an item: numbers, strings, lists and compounds become plain values. */
function nbt(b) {
  let i = 0; const u = (f, n) => { const v = b[f](i); i += n; return v }, str = () => { const n = u('readUInt16BE', 2), s = b.toString('utf8', i, i + n); i += n; return s }
  const val = t => { switch (t) { case 1: return u('readInt8', 1); case 2: return u('readInt16BE', 2); case 3: return u('readInt32BE', 4); case 4: return u('readBigInt64BE', 8); case 5: return u('readFloatBE', 4); case 6: return u('readDoubleBE', 8); case 8: return str()
    case 7: case 11: case 12: { const n = u('readInt32BE', 4), w = { 7: 1, 11: 4, 12: 8 }[t], at = i; i += n * w; return b.subarray(at, i) }
    case 9: { const k = u('readInt8', 1), n = u('readInt32BE', 4); return Array.from({ length: n }, () => val(k)) }
    case 10: { const o = {}; for (let k; (k = u('readInt8', 1));) { const n = str(); o[n] = val(k) } return o } default: throw Error(`nbt tag ${t}`) } }
  const t = u('readInt8', 1); str(); return val(t)
}
/** What the plugin can give: a plain "TYPE amount", our own thing, the saved item itself, or null if only a foreign plugin makes it work. */
function lootItem(item) {
  if (typeof item !== 'string') return Object.keys(item).every(k => ['==', 'v', 'type', 'amount'].includes(k)) ? `${item.type.toLowerCase()} ${item.amount ?? 1}` : null
  const o = nbt(gunzipSync(Buffer.from(item, 'base64'))), c = o.components ?? {}, tags = c['minecraft:custom_data']?.PublicBukkitValues ?? {}, has = p => Object.keys(tags).some(k => k.startsWith(p)), books = Object.keys(c['minecraft:stored_enchantments']?.levels ?? c['minecraft:stored_enchantments'] ?? {})
  if ('spookystash:silver' in tags) return `silver ${o.count}`
  if ('chizyevents-ft:mini-event' in tags) return `mini ${tags['chizyevents-ft:mini-event']}`
  if (has('chizy') || has('essentials:') || books.some(b => !['efficiency', 'fortune', 'mending', 'unbreaking', 'sharpness', 'protection'].includes(b.replace('minecraft:', '')))) return null
  return `saved ${item}`
}
const lootOrder = ['default', 'solid', 'bogat', 'elite', 'legendary'], tables = YAML.parse(read(join(bruh, 'BruhFunLoots/Events/Events-Main/Beacon/Inventory.yml'))).rewards, loot = new Map(); let foreign = 0
lootOrder.forEach((r, n) => tables[r].forEach(({ item, chance }) => { const s = lootItem(item); if (!s) { foreign += !n; return } if (!loot.has(s)) loot.set(s, [0, 0, 0, 0, 0]); loot.get(s)[n] = Math.max(loot.get(s)[n], chance) }))
save('LunarixEvents/loot.yml', yaml({ rarities: lootOrder, items: [...loot].map(([item, chances]) => ({ item, chances: chances.join(',') })) }))
console.log(`event loot: ${loot.size} items, left out because they need foreign plugins: ${foreign}`)

save('LunarixEvents/arena.yml', yaml(YAML.parse(theme(read(join(bruh, 'BruhFunArena/config.yml'))))))

// Structures: only the states of ordinary blocks are taken from the schematics, no block entities, no mobs, no command blocks.
const RENAMED = { 'minecraft:chain': 'minecraft:iron_chain', 'minecraft:grass': 'minecraft:short_grass' }, FORBIDDEN = /command_block|structure_block|jigsaw|structure_void|spawner|light$|test_/
const state = s => { const [, id, props = ''] = /^([\w:]+)(\[.*\])?$/.exec(s); return FORBIDDEN.test(id) ? 'minecraft:air' : (RENAMED[id] ?? id) + props }
/** at(x, y, z) gives the state of a block. */
function blueprint(name, [w, h, l], offset, at) {
  const palette = new Map(), raw = Buffer.alloc(w * h * l * 2); let i = 0
  for (let y = 0; y < h; y++) for (let z = 0; z < l; z++) for (let x = 0; x < w; x++) { const s = state(at(x, y, z)); if (!palette.has(s)) palette.set(s, palette.size); raw.writeUInt16BE(palette.get(s), 2 * i++) }
  save(`LunarixEvents/structures/${name}.yml`, yaml({ size: [w, h, l].join(','), offset: offset.join(','), palette: [...palette.keys()], blocks: gzipSync(raw, { level: 9 }).toString('base64') }))
}
/** Block states of a WorldEdit schematic of version 2 or 3: { size, offset, at }. */
function schematic(file) {
  let s = nbt(gunzipSync(readFileSync(file))); s = s.Schematic ?? s
  const size = [s.Width, s.Height, s.Length], [w, h, l] = size, names = Object.fromEntries(Object.entries(s.Blocks?.Palette ?? s.Palette).map(([k, v]) => [v, k])), data = s.Blocks?.Data ?? s.BlockData, ids = new Uint32Array(w * h * l)
  for (let i = 0, n = 0; n < ids.length; n++) { let v = 0, shift = 0, b; do { b = data[i++]; v |= (b & 127) << shift; shift += 7 } while (b & 128); ids[n] = v }
  return { size, offset: s.Offset ? [0, 4, 8].map(i => s.Offset.readInt32BE(i)) : [0, 0, 0], at: (x, y, z) => names[ids[(y * l + z) * w + x]] }
}
// Taken from the builds by hand: BruhFunEvents/Schematics/*.schem and FakeEvents/schematics/santa.schem
const schematics = join(root, 'bruh/schematics')
for (const f of existsSync(schematics) ? readdirSync(schematics) : []) {
  const name = f.replace('.schem', '').toLowerCase().replace('events', ''), { size, offset, at } = schematic(join(schematics, f)), main = MAIN.find(e => e.toLowerCase() === name)
  const own = main && evYaml(`Events-Main/${main}/Settings.yml`).Generation.Offset, shift = own?.Y ? [own.X, own.Y, own.Z] : [-(size[0] >> 1), Math.min(0, offset[1]), -(size[2] >> 1)] // the middle of it, sunk into the ground as deep as it was
  blueprint(name, size, shift, at); console.log('structure', name, size.join('x'), 'offset', shift.join())
}
