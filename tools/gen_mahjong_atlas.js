#!/usr/bin/env node
/**
 * 像素风麻将图集与桌体贴图生成器（零外部依赖，手写 PNG）：
 * 输出：
 *   common/src/main/resources/assets/ballsports/textures/mahjong/mahjong_tiles_atlas.png (256x192, 8x6 网格, 每格 32x32)
 *   common/src/main/resources/assets/ballsports/textures/block/mahjong_table_top.png   (16x16)
 *   common/src/main/resources/assets/ballsports/textures/block/mahjong_table_side.png  (16x16)
 *   common/src/main/resources/assets/ballsports/textures/block/mahjong_table_leg.png   (16x16)
 *   common/src/main/resources/assets/ballsports/textures/item/mahjong_table.png         (16x16)
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');

const ROOT = path.resolve(__dirname, '..');

const CRC_TABLE = (() => {
  const table = new Int32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    table[n] = c;
  }
  return table;
})();

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, 'ascii');
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(Buffer.concat([typeBuf, data])), 0);
  return Buffer.concat([len, typeBuf, data, crcBuf]);
}

function encodePng(width, height, rgba) {
  const stride = width * 4;
  const raw = Buffer.alloc((stride + 1) * height);
  for (let y = 0; y < height; y++) {
    raw[y * (stride + 1)] = 0;
    rgba.copy(raw, y * (stride + 1) + 1, y * stride, (y + 1) * stride);
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8;
  ihdr[9] = 6;
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

class Image {
  constructor(w, h) {
    this.w = w;
    this.h = h;
    this.data = Buffer.alloc(w * h * 4, 0);
  }
  px(x, y, col) {
    if (x < 0 || y < 0 || x >= this.w || y >= this.h) return;
    const i = (y * this.w + x) * 4;
    this.data[i] = col[0];
    this.data[i + 1] = col[1];
    this.data[i + 2] = col[2];
    this.data[i + 3] = col[3] !== undefined ? col[3] : 255;
  }
  rect(x, y, w, h, col) {
    for (let dy = 0; dy < h; dy++) {
      for (let dx = 0; dx < w; dx++) {
        this.px(x + dx, y + dy, col);
      }
    }
  }
  circle(cx, cy, r, col, innerCol) {
    for (let dy = -r; dy <= r; dy++) {
      for (let dx = -r; dx <= r; dx++) {
        const d2 = dx * dx + dy * dy;
        if (d2 <= r * r) {
          if (innerCol && d2 <= (r - 1.5) * (r - 1.5) && d2 >= 1) {
            this.px(cx + dx, cy + dy, innerCol);
          } else {
            this.px(cx + dx, cy + dy, col);
          }
        }
      }
    }
  }
  bitmap(ox, oy, scale, rows, col) {
    for (let r = 0; r < rows.length; r++) {
      const row = rows[r];
      for (let c = 0; c < row.length; c++) {
        if (row[c] === '#') {
          this.rect(ox + c * scale, oy + r * scale, scale, scale, col);
        }
      }
    }
  }
  save(relPath) {
    const abs = path.join(ROOT, relPath);
    fs.mkdirSync(path.dirname(abs), { recursive: true });
    fs.writeFileSync(abs, encodePng(this.w, this.h, this.data));
    return abs;
  }
}

// 像素字体字模 (5x7 / 7x7)
const GLYPHS = {
  '1': ['..#..', '.##..', '..#..', '..#..', '..#..', '..#..', '.###.'],
  '2': ['.###.', '#...#', '....#', '..##.', '.#...', '#....', '#####'],
  '3': ['.###.', '#...#', '....#', '..##.', '....#', '#...#', '.###.'],
  '4': ['...#.', '..##.', '.#.#.', '#..#.', '#####', '...#.', '...#.'],
  '5': ['#####', '#....', '####.', '....#', '....#', '#...#', '.###.'],
  '6': ['.###.', '#....', '####.', '#...#', '#...#', '#...#', '.###.'],
  '7': ['#####', '....#', '...#.', '..#..', '..#..', '..#..', '..#..'],
  '8': ['.###.', '#...#', '#...#', '.###.', '#...#', '#...#', '.###.'],
  '9': ['.###.', '#...#', '#...#', '.####', '....#', '...#.', '.##..'],
  'WAN': [
    '#######',
    '...#...',
    '.#####.',
    '.#.#.#.',
    '.#.#.#.',
    '#..#..#',
    '...##..',
  ],
  'E': [
    '...#...',
    '#######',
    '..#.#..',
    '.#####.',
    '...#...',
    '..###..',
    '.#.#.#.',
  ],
  'S': [
    '...#...',
    '#######',
    '.#####.',
    '.#.#.#.',
    '.#####.',
    '.#.#.#.',
    '.#...#.',
  ],
  'W': [
    '#######',
    '..#.#..',
    '.#####.',
    '.#.#.#.',
    '.##.##.',
    '.#...#.',
    '.#####.',
  ],
  'N': [
    '.#...#.',
    '.#...#.',
    '##..###',
    '.#..#..',
    '.#..#..',
    '##..#.#',
    '....###',
  ],
  'Z': [
    '...#...',
    '#######',
    '#..#..#',
    '#..#..#',
    '#######',
    '...#...',
    '...#...',
  ],
  'F': [
    '.#..#..',
    '#######',
    '..#..#.',
    '.#####.',
    '..#.#..',
    '.#.#.#.',
    '#...#.#',
  ],
  'ZHUANG': [
    '...#...',
    '.#####.',
    '.#.....',
    '.#.###.',
    '#..#...',
    '#..#...',
    '..#####',
  ],
};

const C = {
  IVORY: [246, 242, 228],
  IVORY_HI: [255, 253, 246],
  IVORY_SH: [215, 208, 188],
  BORDER: [148, 140, 120],
  RED: [204, 34, 42],
  DARK_RED: [148, 22, 28],
  GREEN: [24, 138, 66],
  DARK_GREEN: [16, 92, 44],
  BLUE: [28, 78, 178],
  INK: [26, 30, 38],
  GOLD: [218, 168, 42],
  PINK: [224, 96, 148],
  CYAN: [42, 166, 186],
  BACK: [25, 122, 72],
  BACK_HI: [44, 156, 96],
  BACK_SH: [16, 86, 48],
  FELT: [24, 92, 56],
  FELT2: [28, 102, 62],
  WOOD: [92, 56, 32],
  WOOD_HI: [122, 76, 44],
  WOOD_SH: [62, 36, 20],
};

function drawTileBase(img, cellIdx) {
  const col = cellIdx % 8;
  const row = Math.floor(cellIdx / 8);
  const ox = col * 32;
  const oy = row * 32;
  img.rect(ox, oy, 32, 32, C.BORDER);
  img.rect(ox + 1, oy + 1, 30, 30, C.IVORY_SH);
  img.rect(ox + 2, oy + 2, 28, 28, C.IVORY);
  img.rect(ox + 2, oy + 2, 28, 2, C.IVORY_HI);
  return [ox, oy];
}

function drawBambooStick(img, cx, topY, h, col) {
  img.rect(cx - 1, topY, 3, h, col);
  img.rect(cx - 2, topY, 5, 2, col);
  img.rect(cx - 2, topY + Math.floor(h / 2), 5, 2, col);
  img.rect(cx - 2, topY + h - 2, 5, 2, col);
}

function buildAtlas() {
  const img = new Image(256, 192);

  // 0..8: 1-9 万
  for (let n = 1; n <= 9; n++) {
    const [ox, oy] = drawTileBase(img, n - 1);
    img.bitmap(ox + 11, oy + 4, 2, GLYPHS[String(n)], C.INK);
    img.bitmap(ox + 9, oy + 17, 2, GLYPHS.WAN, C.RED);
  }

  // 9..17: 1-9 条
  for (let n = 1; n <= 9; n++) {
    const [ox, oy] = drawTileBase(img, 9 + (n - 1));
    if (n === 1) {
      // 一条（索子鸟/翠竹徽章）
      img.circle(ox + 16, oy + 14, 7, C.GREEN, C.GOLD);
      img.rect(ox + 14, oy + 10, 4, 14, C.RED);
      img.rect(ox + 11, oy + 22, 10, 3, C.DARK_GREEN);
    } else if (n === 2) {
      drawBambooStick(img, ox + 16, oy + 5, 9, C.GREEN);
      drawBambooStick(img, ox + 16, oy + 17, 9, C.GREEN);
    } else if (n === 3) {
      drawBambooStick(img, ox + 16, oy + 5, 9, C.GREEN);
      drawBambooStick(img, ox + 10, oy + 17, 9, C.GREEN);
      drawBambooStick(img, ox + 22, oy + 17, 9, C.GREEN);
    } else if (n === 4) {
      drawBambooStick(img, ox + 10, oy + 5, 9, C.GREEN);
      drawBambooStick(img, ox + 22, oy + 5, 9, C.GREEN);
      drawBambooStick(img, ox + 10, oy + 17, 9, C.GREEN);
      drawBambooStick(img, ox + 22, oy + 17, 9, C.GREEN);
    } else if (n === 5) {
      drawBambooStick(img, ox + 9, oy + 5, 9, C.GREEN);
      drawBambooStick(img, ox + 23, oy + 5, 9, C.GREEN);
      drawBambooStick(img, ox + 16, oy + 11, 9, C.RED);
      drawBambooStick(img, ox + 9, oy + 18, 9, C.GREEN);
      drawBambooStick(img, ox + 23, oy + 18, 9, C.GREEN);
    } else if (n === 6) {
      for (const x of [9, 16, 23]) {
        drawBambooStick(img, ox + x, oy + 5, 9, C.GREEN);
        drawBambooStick(img, ox + x, oy + 18, 9, C.GREEN);
      }
    } else if (n === 7) {
      drawBambooStick(img, ox + 16, oy + 4, 7, C.RED);
      for (const x of [9, 16, 23]) {
        drawBambooStick(img, ox + x, oy + 13, 6, C.GREEN);
        drawBambooStick(img, ox + x, oy + 21, 6, C.GREEN);
      }
    } else if (n === 8) {
      for (const x of [8, 13, 19, 24]) {
        drawBambooStick(img, ox + x, oy + 5, 9, C.GREEN);
        drawBambooStick(img, ox + x, oy + 18, 9, C.GREEN);
      }
    } else {
      for (const [idx, x] of [[0, 9], [1, 16], [2, 23]]) {
        const col = idx === 1 ? C.RED : C.GREEN;
        drawBambooStick(img, ox + x, oy + 4, 7, col);
        drawBambooStick(img, ox + x, oy + 13, 7, col);
        drawBambooStick(img, ox + x, oy + 22, 6, col);
      }
    }
  }

  // 18..26: 1-9 饼
  const bingLayouts = {
    1: [[16, 16, 7, C.RED]],
    2: [[16, 9, 4, C.GREEN], [16, 22, 4, C.BLUE]],
    3: [[8, 8, 3, C.BLUE], [16, 16, 3, C.RED], [24, 24, 3, C.GREEN]],
    4: [[10, 10, 4, C.BLUE], [22, 10, 4, C.GREEN], [10, 22, 4, C.GREEN], [22, 22, 4, C.BLUE]],
    5: [[8, 8, 3, C.BLUE], [24, 8, 3, C.GREEN], [16, 16, 3, C.RED], [8, 24, 3, C.GREEN], [24, 24, 3, C.BLUE]],
    6: [[10, 7, 3, C.GREEN], [22, 7, 3, C.GREEN], [10, 16, 3, C.RED], [22, 16, 3, C.RED], [10, 25, 3, C.RED], [22, 25, 3, C.RED]],
    7: [[8, 7, 2, C.GREEN], [16, 9, 2, C.GREEN], [24, 11, 2, C.GREEN], [10, 18, 3, C.RED], [22, 18, 3, C.RED], [10, 25, 3, C.RED], [22, 25, 3, C.RED]],
    8: [[10, 6, 2, C.BLUE], [22, 6, 2, C.BLUE], [10, 13, 2, C.BLUE], [22, 13, 2, C.BLUE], [10, 20, 2, C.BLUE], [22, 20, 2, C.BLUE], [10, 26, 2, C.BLUE], [22, 26, 2, C.BLUE]],
    9: [
      [8, 7, 3, C.GREEN], [16, 7, 3, C.GREEN], [24, 7, 3, C.GREEN],
      [8, 16, 3, C.RED], [16, 16, 3, C.RED], [24, 16, 3, C.RED],
      [8, 25, 3, C.BLUE], [16, 25, 3, C.BLUE], [24, 25, 3, C.BLUE],
    ],
  };
  for (let n = 1; n <= 9; n++) {
    const [ox, oy] = drawTileBase(img, 18 + (n - 1));
    for (const [cx, cy, r, col] of bingLayouts[n]) {
      img.circle(ox + cx, oy + cy, r, col, C.IVORY);
    }
  }

  // 27..30: 东南西北
  const windGlyphs = [GLYPHS.E, GLYPHS.S, GLYPHS.W, GLYPHS.N];
  for (let i = 0; i < 4; i++) {
    const [ox, oy] = drawTileBase(img, 27 + i);
    img.bitmap(ox + 6, oy + 6, 3, windGlyphs[i], C.INK);
  }

  // 31..33: 中发白
  {
    const [ox, oy] = drawTileBase(img, 31);
    img.bitmap(ox + 6, oy + 6, 3, GLYPHS.Z, C.RED);
  }
  {
    const [ox, oy] = drawTileBase(img, 32);
    img.bitmap(ox + 6, oy + 6, 3, GLYPHS.F, C.GREEN);
  }
  {
    const [ox, oy] = drawTileBase(img, 33);
    img.rect(ox + 6, oy + 5, 20, 22, C.BLUE);
    img.rect(ox + 9, oy + 8, 14, 16, C.IVORY);
  }

  // 34..41: 8 花牌
  const flowerColors = [C.GREEN, C.RED, C.GOLD, C.CYAN, C.PINK, C.BLUE, C.DARK_GREEN, C.GOLD];
  for (let i = 0; i < 8; i++) {
    const [ox, oy] = drawTileBase(img, 34 + i);
    const col = flowerColors[i];
    img.bitmap(ox + 5, oy + 4, 1, GLYPHS[String(i + 1)], col);
    img.circle(ox + 17, oy + 18, 6, col, C.IVORY);
    img.circle(ox + 17, oy + 18, 2, C.GOLD);
  }

  // 42: 牌背 (翡翠绿)
  {
    const ox = (42 % 8) * 32;
    const oy = Math.floor(42 / 8) * 32;
    img.rect(ox, oy, 32, 32, C.BACK_SH);
    img.rect(ox + 2, oy + 2, 28, 28, C.BACK);
    img.rect(ox + 3, oy + 3, 26, 2, C.BACK_HI);
    img.rect(ox + 5, oy + 5, 22, 22, C.BACK_SH);
    img.rect(ox + 7, oy + 7, 18, 18, C.BACK);
  }

  // 43: 牌侧 (象牙白)
  {
    const ox = (43 % 8) * 32;
    const oy = Math.floor(43 / 8) * 32;
    img.rect(ox, oy, 32, 32, C.IVORY_SH);
    img.rect(ox + 2, oy + 2, 28, 28, C.IVORY);
  }

  // 44: 桌布呢绒
  {
    const ox = (44 % 8) * 32;
    const oy = Math.floor(44 / 8) * 32;
    img.rect(ox, oy, 32, 32, C.FELT);
    for (let y = 0; y < 32; y += 2) {
      for (let x = (y % 4 === 0 ? 0 : 1); x < 32; x += 2) {
        img.px(ox + x, oy + y, C.FELT2);
      }
    }
  }

  // 45: 立直棒
  {
    const ox = (45 % 8) * 32;
    const oy = Math.floor(45 / 8) * 32;
    img.rect(ox, oy, 32, 32, C.IVORY);
    img.rect(ox, oy, 32, 4, C.BORDER);
    img.rect(ox, oy + 28, 32, 4, C.BORDER);
    img.circle(ox + 16, oy + 16, 4, C.RED);
  }

  // 46: 庄家标记
  {
    const ox = (46 % 8) * 32;
    const oy = Math.floor(46 / 8) * 32;
    img.rect(ox, oy, 32, 32, C.GOLD);
    img.rect(ox + 2, oy + 2, 28, 28, C.DARK_RED);
    img.bitmap(ox + 6, oy + 6, 3, GLYPHS.ZHUANG, C.GOLD);
  }

  // 47: 保留空白象牙块
  drawTileBase(img, 47);

  img.save('common/src/main/resources/assets/ballsports/textures/mahjong/mahjong_tiles_atlas.png');
}

function buildTableBlockTextures() {
  // top
  const top = new Image(16, 16);
  top.rect(0, 0, 16, 16, C.FELT);
  for (let y = 0; y < 16; y += 2) {
    for (let x = (y % 4 === 0 ? 0 : 1); x < 16; x += 2) {
      top.px(x, y, C.FELT2);
    }
  }
  top.rect(0, 0, 16, 2, C.WOOD);
  top.rect(0, 14, 16, 2, C.WOOD);
  top.rect(0, 0, 2, 16, C.WOOD);
  top.rect(14, 0, 2, 16, C.WOOD);
  top.save('common/src/main/resources/assets/ballsports/textures/block/mahjong_table_top.png');

  // side
  const side = new Image(16, 16);
  side.rect(0, 0, 16, 16, C.WOOD_SH);
  side.rect(0, 2, 16, 3, C.WOOD_HI);
  side.rect(0, 5, 16, 5, C.WOOD);
  side.rect(2, 10, 12, 6, C.WOOD_SH);
  side.save('common/src/main/resources/assets/ballsports/textures/block/mahjong_table_side.png');

  // leg
  const leg = new Image(16, 16);
  leg.rect(0, 0, 16, 16, C.WOOD_SH);
  leg.rect(2, 0, 12, 16, C.WOOD);
  leg.save('common/src/main/resources/assets/ballsports/textures/block/mahjong_table_leg.png');

  // item icon
  const item = new Image(16, 16);
  item.rect(1, 2, 14, 12, C.WOOD);
  item.rect(2, 3, 12, 10, C.FELT);
  item.rect(5, 5, 3, 4, C.IVORY);
  item.rect(9, 7, 3, 4, C.IVORY);
  item.px(6, 7, C.RED);
  item.px(10, 9, C.GREEN);
  item.save('common/src/main/resources/assets/ballsports/textures/item/mahjong_table.png');
}

buildAtlas();
buildTableBlockTextures();
console.log('Generated mahjong_tiles_atlas.png (256x192) and mahjong_table block/item textures.');
