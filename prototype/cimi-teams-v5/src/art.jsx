import React, { memo } from 'react'
import {
  UsersRound,
  Boxes,
  PenTool,
  Code2,
  ChartNoAxesCombined,
  Search,
  ShieldCheck,
  Layers3,
} from 'lucide-react'

const sprites = {
  cimi: [
    '       cc       ',
    '       dd       ',
    '    bbbbbbbb    ',
    '  bbhhhhhhhhbb  ',
    '  bhhbbbbbbbbd  ',
    ' bbbddddddddbbb ',
    'dbbdkkkkkkkkdbbd',
    'dbbdkkwwkkwwdbbd',
    'dbbdkkwwkkwwdbbd',
    ' bbdkkkkkkkkdbb ',
    '  ddbbbbbbbbdd  ',
    '    dddddddd    ',
    '   bbwhhhhbbb   ',
    '  dbbbwbbwbbbd  ',
    '   dd      dd   ',
  ],
  pm: [
    '  oo        oo  ',
    '  poo      oop  ',
    '  phoooooooohp  ',
    '  phhoooooohhp  ',
    ' ooowwwwwwwwooo ',
    ' opwwwwwwwwwwpo ',
    ' opwwkkwwkkwwpo ',
    ' ppwwkkwwkkwwpp ',
    '  opwwwhhwwwpo  ',
    '   ppoowwoopp   ',
    '    oooooooo    ',
    '   powowwowop   ',
    '   ppwwwwwwpp   ',
    '    pp    pp    ',
  ],
  ux: [
    '   jj     jj    ',
    '  jhhj   jhhj   ',
    '  jhhj   jhhj   ',
    '  jlllllllllj   ',
    ' jlhhhhhhhhhllj ',
    ' jhljjjjjjjjllj ',
    'jlljkkkkkkkkjllj',
    'jlljkkwwkkwwjllj',
    ' jjkkkwwkkwwkjj ',
    '  jljkkkkkkjlj  ',
    '   jhllyyllhj   ',
    '   jlllllllj    ',
    '  jljwhhhw jlj  ',
    '   jj      jj   ',
  ],
  dev: [
    '  gg        gg  ',
    '  eqq      qqe  ',
    '   egggggggge   ',
    '  gqqqqqqqqqqg  ',
    ' eggeeeeeeeegge ',
    'eggkkkkkkkkkkgge',
    'eggkkwwkkwwkkgge',
    'eggkkwwkkwwkkgge',
    ' egkkkkkkkkkkge ',
    '  egggggggggge  ',
    '   eqqqqqqqqe   ',
    '  gggkgwwgkggg  ',
    '  egeeggggeeeg  ',
    '    ee    ee    ',
  ],
  data: [
    '       ooo      ',
    '        p       ',
    '    oooooooo    ',
    '   oyyyyyyyyo   ',
    '  oyooooooooyo  ',
    ' oypkkkkkkkkpyo ',
    'poykkkkkkkkkkyop',
    'poykkwwkkwwkkyop',
    ' oykkwwkkwwkkyo ',
    '  poookkkkooop  ',
    '   poyyyyyyop   ',
    '  ooyyowwoyyoo  ',
    '   ppoyyyyopp   ',
    '    pp    pp    ',
  ],
}
Object.assign(sprites, {
  arch: [
    '      hhhh      ',
    '    hhbbbbhh    ',
    '   hhbbbbbbhh   ',
    '  bbbbddddbbbb  ',
    ' dbdwwwwwwwwdbd ',
    ' ddkdddhdddkddd ',
    'hbkdkkdhkkkdkbhh',
    'hbkdkkdhkkkdkbhh',
    ' dkdddhhdddkdd  ',
    '  ddddkkdddddd  ',
    '   dbbbbbbbbd   ',
    '    dwwwwwwd    ',
    '   dhhdbbdhhd   ',
    '    dd    dd    ',
  ],
  qa: [
    '  oo        oo  ',
    '  oppppppppppo  ',
    '  pyyyyyyyyyyp  ',
    ' ppookkkkkkoopp ',
    ' ppyykkkkkkyypp ',
    'ppyykkwwwwkkyypp',
    'ppyykkwbbwkkyypp',
    'ppyykkwbbwkkyypp',
    ' ppyykkwwkkyypp ',
    ' ppookkkkkkoopp ',
    '  pyyyyyyyyyyp  ',
    '   pppppppppp   ',
    '   pop    pop   ',
  ],
  safe: [
    '      rrrr      ',
    '    rrrvvrrr    ',
    '  rrvvvvvvvvrr  ',
    '  rvvrvvvvvrvr  ',
    ' rvrrrrrrrrrrvr ',
    ' rkrkkkkkkkkrkr ',
    ' rkrrwwrrwwrrkr ',
    ' rkrkwwkkwwkrkr ',
    ' rrrkkkkkkkkrrr ',
    '  rrrrvvvvrrrr  ',
    '    rrvvvvrr    ',
    '   rrvrrrrvrr   ',
    '    rr    rr    ',
  ],
  dbot: [
    '     tttttt     ',
    '   ttsssssstt   ',
    '  tsssssssssst  ',
    '  tttttttttttt  ',
    '  tsssssssssst  ',
    ' tttkkkkkkkkttt ',
    'tskttwwkkwwttkst',
    'tskttwwkkwwttkst',
    ' tttkkkkkkkkttt ',
    '  tsssssssssst  ',
    '  tttttttttttt  ',
    '   tsssttssst   ',
    '    tt    tt    ',
  ],
})
const palette = {
  t: '#156078',
  s: '#48c3dc',
  r: '#a73f61',
  v: '#fc8da1',
  k: '#17284b',
  d: '#1747be',
  b: '#3876ff',
  h: '#8ecaff',
  c: '#ff8544',
  w: '#fff',
  o: '#ff9252',
  p: '#cb551d',
  y: '#ffe59a',
  l: '#aa89fe',
  j: '#6a46c5',
  q: '#88efca',
  g: '#31bf99',
  e: '#08765f',
}
function rectPath(rows) {
  let paths = {}
  rows.forEach((r, y) =>
    Array.from(r).forEach((c, x) => {
      if (c !== ' ') paths[c] = (paths[c] || '') + 'M' + x + ' ' + y + 'h1v1h-1z'
    }),
  )
  return Object.entries(paths).map(([c, d]) => <path key={c} fill={palette[c]} d={d} />)
}
const bots = Object.fromEntries(Object.entries(sprites).map(([k, s]) => [k, rectPath(s)]))
const people = {
  me: ['#bdd8ed', '#202732', '#f6bd94', '#385e85'],
  yan: ['#f4d3c0', '#472930', '#ffd1af', '#a14a36'],
  lu: ['#d3dfc0', '#383634', '#ebb790', '#3f685a'],
  guest: ['#d5cff1', '#302b44', '#edaa88', '#635896'],
}
function Portrait({ colors, size }) {
  const [bg, hair, skin, coat] = colors
  return (
    <svg className="portrait" viewBox="0 0 40 40" width={size} height={size} aria-hidden>
      <rect width="40" height="40" fill={bg} />
      <path d="M1 41Q5 30 15 29H25Q35 30 39 41" fill={coat} />
      <path d="M16 24h9v7l-4 5-5-5" fill={skin} />
      <path d="M16 25h9v3l-9 3" fill="#a0513c" opacity=".55" />
      <path d="M10 13Q10 6 21 6T32 13L30 24Q26 29 22 29Q16 29 12 22Q8 25 8 19Q8 17 12 18" fill={skin} />
      <path
        d="M11 19L8 15Q5 7 14 6Q22 -1 30 6L34 7L32 10L34 13L30 17Q29 11 27 11Q23 15 15 14L14 20Z"
        fill={hair}
      />
      <g fill="#242436">
        <circle cx="19" cy="19" r="1" />
        <circle cx="28" cy="19" r="1" />
      </g>
      <path d="M21 24Q23 25.5 26 23" stroke="#854139" strokeLinecap="round" strokeWidth="1.1" fill="none" />
      <path d="M15 28L21 34L17 36L12 30 M26 28L21 34L25 36L29 31" fill="white" />
    </svg>
  )
}
export function Figure({ item, type, size }) {
  let id = item.id || '',
    key = item.avatar || id
  if (type === 'member') return <Portrait size={size} colors={people[id] || people.guest} />
  if (type === 'room') {
    const [Icon, ink, bg] = {
      sprint: [Code2, '#2d69e0', '#e1edff'],
      studio: [PenTool, '#8553d9', '#efe7ff'],
      sales: [ChartNoAxesCombined, '#178970', '#d8f5ed'],
      secure: [ShieldCheck, '#ad620e', '#ffedd0'],
      insight: [Search, '#d66a36', '#ffebdf'],
      platform: [Layers3, '#157da0', '#d3f1fb'],
    }[id] || [Boxes, '#5a72bc', '#e6ecff']
    return (
      <span
        aria-hidden
        style={{
          background: bg,
          color: ink,
          width: size,
          height: size,
          borderRadius: Math.round(size * 0.3),
          display: 'grid',
          placeItems: 'center',
        }}
      >
        <Icon size={Math.round(size * 0.66)} style={{ strokeWidth: 2.2 }} />
      </span>
    )
  }
  let idx = Array.from(id).reduce((a, v) => a + v.charCodeAt(0), 0)
  return (
    <svg
      viewBox="0 -1 16 17"
      width={size}
      height={size}
      aria-hidden
      shapeRendering="crispEdges"
      style={{ filter: bots[key] ? '' : 'hue-rotate(' + (idx % 355) + 'deg)' }}
    >
      {bots[key] || Object.values(bots)[idx % 5]}
    </svg>
  )
}

// The small landscape is drawn on a pixel grid. Static seed keeps the terrain identical on every render.
function rangeArt() {
  const W = 260,
    H = 81,
    grid = Array.from({ length: H }, () => Array(W).fill(''))
  let seed = 7183
  const rnd = () => ((seed = (seed * 16807) % 2147483647) - 1) / 2147483646
  function dot(x, y, c) {
    if (grid[y] && x >= 0 && x < W) grid[y][x] = c
  }
  function box(x, y, w, h, c) {
    for (let i = 0; i < w; i++) for (let j = 0; j < h; j++) dot(x + i, y + j, c)
  }
  function oval(cx, cy, rx, ry, c) {
    for (let x = -rx; x <= rx; x++)
      for (let y = -ry; y <= ry; y++) if ((x * x) / rx ** 2 + (y * y) / ry ** 2 < 1.04) dot(cx + x, cy + y, c)
  }
  function cloud(x, y, w) {
    const a = '#dfecff',
      b = '#f0f6ff'
    for (let i = 0; i < w; i++) {
      let h = Math.max(
        1,
        Math.round(
          (0.1 + 0.65 * Math.sin((i / w) * 3.14) + 0.16 * Math.sin(i * 0.56) + 0.12 * Math.cos(i * 0.4)) *
            w *
            0.16,
        ),
      )
      box(x + i, y - h, 1, h, b)
      if (i > 3 && i < w - 2) box(x + i, y - (i % 24 > 12 ? 1 : 2), 1, i % 24 > 12 ? 1 : 2, a)
    }
    box(x - 6, y - 1, 9, 1, a)
    box(x + w - 2, y + 2, 7, 1, b)
  }
  cloud(63, 39, 35)
  cloud(141, 20, 25)
  cloud(190, 32, 47)
  cloud(214, 27, 20)
  cloud(26, 54, 19)
  oval(101, 30, 10, 10, '#ffb255')
  box(94, 35, 15, 1, '#ffce79')
  box(94, 37, 15, 1, '#fff')
  box(89, 40, 23, 1, '#ffdea4')
  box(86, 31, 11, 1, '#fff')
  box(80, 31, 5, 1, '#ffdda4')
  const height = (pts, x) => {
    for (let i = 1; i < pts.length; i++) {
      let [a, b] = pts[i - 1],
        [c, d] = pts[i]
      if (x <= c) return b + ((d - b) * (x - a)) / (c - a)
    }
    return H
  }
  function ridge(pts, pal, roughness, snow = 0) {
    let jump = 0
    for (let x = pts[0][0]; x < pts.at(-1)[0]; x++) {
      jump = jump * 0.68 + (rnd() - 0.5) * roughness
      let top = Math.round(height(pts, x) + jump),
        right = height(pts, x + 3) > height(pts, x - 1)
      for (let y = top; y < H; y++) {
        const snowline = top + (snow - top) * 0.46 + Math.sin(x * 0.7) * 2 + rnd() * 2
        let shade = (right ? 1 : 0) + (rnd() > 0.95 ? 1 : 0)
        let c = pal[Math.min(2, shade)]
        if (snow && y < snowline) c = right ? '#d8e9ff' : '#f8fbff'
        else if (snow && y - top < 3 && !right) c = '#e6f2ff'
        else if (snow && Math.sin(0.45 * x + 0.42 * y) > 0.48 && right && rnd() > 0.18) c = pal[2]
        dot(x, y, c)
      }
    }
  }
  ridge(
    [
      [10, 77],
      [48, 55],
      [60, 60],
      [86, 44],
      [98, 51],
      [118, 36],
      [153, 51],
      [207, 37],
      [255, 66],
    ],
    ['#e5f0ff', '#d8eaff', '#cde3ff'],
    2,
  )
  ridge(
    [
      [33, 78],
      [80, 56],
      [94, 60],
      [120, 42],
      [129, 44],
      [153, 26],
      [180, 48],
      [191, 44],
      [215, 54],
      [246, 50],
      [260, 80],
    ],
    ['#c1ddff', '#a6caff', '#91bcff'],
    2.4,
    53,
  )
  ridge(
    [
      [12, 80],
      [37, 72],
      [63, 64],
      [78, 52],
      [85, 55],
      [109, 65],
      [135, 58],
      [154, 47],
      [179, 58],
      [211, 50],
      [237, 46],
      [260, 69],
    ],
    ['#94c2ff', '#80b3fa', '#77b0fc'],
    1.75,
  )
  const tree = (x, y, h, a, b) => {
    box(x, y - h, 1, h, a)
    for (let n = 2; n < h - 1; n++) {
      let w = Math.round(n * 0.19 - (n % 5 === 0 ? 1 : 0))
      for (let i = -w; i <= w; i++) if (rnd() < 0.87) dot(x + i, y - h + n, i < 0 && rnd() > 0.15 ? b : a)
    }
  }
  for (let i = 0; i < 95; i++) {
    let x = 14 + Math.floor(rnd() * 242)
    tree(x, Math.floor(68 - 9 * Math.cos((x - 50) / 31)), 3 + Math.floor(rnd() * 10), '#6ba6f5', '#96c4ff')
  }
  ridge(
    [
      [3, 81],
      [56, 62],
      [72, 70],
      [111, 71],
      [148, 65],
      [168, 61],
      [214, 61],
      [246, 56],
      [260, 76],
    ],
    ['#5996f5', '#4788e6', '#69a5fa'],
    1.8,
  )
  for (let y = 68; y < H; y++)
    for (let x = 13; x < 179; x++)
      if (y >= 69 && x > 24 + (y - 69) * 3) dot(x, y, rnd() < 0.025 ? '#c9e7ff' : '#e4f4ff')
  for (let i = 0; i < 36; i++)
    box(
      50 + Math.floor(rnd() * 91),
      70 + Math.floor(rnd() * 11),
      2 + Math.floor(rnd() * 9),
      1,
      rnd() < 0.4 ? '#acd6ff' : '#fff',
    )
  for (let x of [38, 55, 62, 67, 74, 80, 133, 146, 158, 225, 233, 244])
    tree(x, 75, 9 + Math.floor(rnd() * 16), '#3273dc', '#549af4')
  for (let [x, h] of [
    [162, 22],
    [169, 28],
    [229, 30],
    [238, 40],
    [246, 23],
    [253, 19],
    [41, 17],
    [48, 24],
    [56, 16],
  ])
    tree(x, 76, h, '#1959bf', '#3274d6')
  ridge(
    [
      [0, 81],
      [27, 76],
      [40, 73],
      [58, 76],
      [78, 81],
      [105, 82],
      [142, 73],
      [181, 67],
      [201, 67],
      [227, 70],
      [248, 66],
      [260, 73],
    ],
    ['#234fa5', '#16468f', '#113679'],
    1.7,
  )
  for (let x = 0; x < W; x++) {
    let y = grid.findIndex((r, i) => i > 63 && ['#234fa5', '#16468f', '#113679'].includes(r[x]))
    if (y < 0) continue
    let grass = 1 + Math.floor(3 * rnd())
    box(x, y - 1, 1, grass, rnd() < 0.6 ? '#4c88f3' : '#84bdff')
    if (rnd() < 0.24) box(x, y + grass - 1, 1, 1, '#b8dcff')
    if (rnd() < 0.2) box(x, y - 2 - Math.floor(rnd() * 2), 1, 2, rnd() < 0.5 ? '#ffb54b' : '#386add')
    if (rnd() < 0.36) box(x, y + 4 + Math.floor(4 * rnd()), 3, 1, '#2561be')
  }
  // A tiny team member looking out across the valley with its scarf facing the breeze.
  const character = [
    '          oo           ',
    '         oyyo          ',
    '          oo           ',
    '          k            ',
    '          k            ',
    '     kkkkkkkkkkkkk     ',
    '    kwwwwhhhhhhhhhkk   ',
    '   kwwhhhhhhbbbbbbbdk  ',
    '   khhbbbbbbbbbbbbbddk ',
    '  kbbbbbbbbbbbbbbhbddk ',
    '  kkkkkkkkkkkkbbbhbddk ',
    ' kddddddddddddkbbddddk ',
    ' kkkkkkkkkkkkkkbbkhhdk ',
    ' kkkwwkkkkwwkkkbbkhhdk ',
    ' kkkwwkkkkwwkkkbbkbbdk ',
    ' kkkwwkkkkwwkkkbbkdddk ',
    ' kkkkkkkkkkkkkkbbddddk ',
    '  kdddddddddddbbddddk  ',
    '   kkkkkkkkkkkkkkkkk   ',
    '     kooyyyyyyoook     ',
    '     koooooooopppk     ',
    '    kbbhhhhhbdddbdk    ',
    '   khkwwwwwwbbdhhbdk   ',
    '   khkwbbbbwbbdhbbdk   ',
    '   kbkwbyybwbbdbbbdk   ',
    '   kdkwwwwwwbbdkddk    ',
    '    kbbbbbbbbddkkk     ',
    '     kkkkkkkkkkk       ',
    '     kbbk   kbbdk      ',
    '    kdddk   kdddk      ',
    '    kkkkk   kkkkk      ',
  ]
  for (let i = 0; i < 21; i++) {
    let y = 55 - Math.floor(i / 5 + 1.6 * Math.sin(i / 4))
    box(201 + i, y, 1, i > 15 ? 2 : 3, '#f97428')
    dot(201 + i, y, '#ffb744')
  }
  character.forEach((r, y) =>
    Array.from(r).forEach((c, x) => {
      if (c !== ' ') dot(185 + x, 37 + y, palette[c])
    }),
  )
  for (const [x, y] of [
    [65, 22],
    [73, 19],
    [126, 26],
    [177, 15],
    [184, 12],
  ]) {
    box(x, y, 2, 1, '#3862a9')
    dot(x + 2, y + 1, '#3862a9')
    box(x + 3, y, 2, 1, '#3862a9')
  }
  for (let x = 0; x < W; x++)
    for (let y = 0; y < H; y++)
      if (x < Math.max(0, (81 - y) * 0.93) + rnd() * 18 || x > 258 - rnd() * 6 - (81 - y) * 0.38)
        grid[y][x] = ''
  const paths = {}
  grid.forEach((row, y) => {
    for (let x = 0; x < W; ) {
      let c = row[x],
        start = x
      while (row[x] === c && x < W) x++
      if (c) paths[c] = (paths[c] || '') + 'M' + start + ' ' + y + 'h' + (x - start) + 'v1H' + start + 'Z'
    }
  })
  return Object.entries(paths).map(([c, d]) => <path key={c} fill={c} d={d} />)
}
const art = rangeArt()
export const Landscape = memo(function Landscape() {
  return (
    <svg className="landscape" viewBox="0 0 260 81" shapeRendering="crispEdges" aria-hidden="true">
      {art}
    </svg>
  )
})
