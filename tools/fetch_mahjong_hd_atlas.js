#!/usr/bin/env node
/**
 * 高清开源麻将牌图集构建器（从 CC0 1.0 公有领域仓库 FluffyStuff/riichi-mahjong-tiles 拉取并合成）。
 *
 * 输出：
 *   common/src/main/resources/assets/ballsports/textures/mahjong/mahjong_tiles_atlas.png (1024x1024, 8x8 网格, 每格 128x128)
 *   common/src/main/resources/assets/ballsports/textures/block/mahjong_table_top.png   (64x64)
 *   common/src/main/resources/assets/ballsports/textures/block/mahjong_table_side.png  (64x64)
 *   common/src/main/resources/assets/ballsports/textures/block/mahjong_table_leg.png   (64x64)
 *   common/src/main/resources/assets/ballsports/textures/item/mahjong_table.png         (64x64)
 *
 * 图集格位索引（8x8 = 64 格，每格 128x128）：
 *   0..8   一万..九万 (Man1..9)
 *   9..17  一条..九条 (Sou1..9)
 *   18..26 一饼..九饼 (Pin1..9)
 *   27..30 东南西北   (Ton, Nan, Shaa, Pei)
 *   31..33 中发白     (Chun, Hatsu, Haku)  -- 与 MahjongTile.java ID 严格对齐
 *   34..41 春夏秋冬梅兰竹菊 (叠加在 Front.png 上)
 *   42     翡翠绿/竹青牌背
 *   43     象牙白牌身侧面
 *   44     高级编织绿绒布（含细腻织纹、暗角渐晕与淡金框线）
 *   45     千点立直棒
 *   46     庄家金徽章
 *   47     白板空白基面 (Front.png)
 *   48..53 骰子 1..6 点
 *   54     深红木/黑胡桃木纹
 *   55     深色亚克力电动控制面板
 *   56     拉丝香槟金/黄铜金属
 *   57     深棕菱格压纹皮质（麻将椅坐垫/靠背）
 *   58     半透明亚克力骰盘罩
 *   59     半透明淡金选中高亮框
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');

const ROOT = path.resolve(__dirname, '..');
const CACHE_DIR = path.join(__dirname, '.cache', 'fluffystuff-tiles');

const MIRRORS = [
  'https://raw.githubusercontent.com/FluffyStuff/riichi-mahjong-tiles/master/Export/Regular/',
  'https://cdn.jsdelivr.net/gh/FluffyStuff/riichi-mahjong-tiles@master/Export/Regular/',
];

const TILE_FILES = [
  // 0..8 万
  'Man1.png', 'Man2.png', 'Man3.png', 'Man4.png', 'Man5.png', 'Man6.png', 'Man7.png', 'Man8.png', 'Man9.png',
  // 9..17 条
  'Sou1.png', 'Sou2.png', 'Sou3.png', 'Sou4.png', 'Sou5.png', 'Sou6.png', 'Sou7.png', 'Sou8.png', 'Sou9.png',
  // 18..26 饼
  'Pin1.png', 'Pin2.png', 'Pin3.png', 'Pin4.png', 'Pin5.png', 'Pin6.png', 'Pin7.png', 'Pin8.png', 'Pin9.png',
  // 27..30 东南西北
  'Ton.png', 'Nan.png', 'Shaa.png', 'Pei.png',
  // 31..33 中发白 (MahjongTile: 31=ZHONG, 32=FA, 33=BAI)
  'Chun.png', 'Hatsu.png', 'Haku.png',
];

const BASE_FILES = ['Front.png', 'Back.png'];

// ---------- PNG 编解码（零外部依赖，支持 RGB/RGBA 8-bit 非交错 PNG） ----------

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

function pngChunk(type, data) {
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
    pngChunk('IHDR', ihdr),
    pngChunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
    pngChunk('IEND', Buffer.alloc(0)),
  ]);
}

function decodePng(buf, label) {
  const sig = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  if (buf.length < 33 || !buf.subarray(0, 8).equals(sig)) {
    throw new Error(`Invalid PNG signature for ${label}`);
  }
  let off = 8;
  let ihdr = null;
  const idats = [];
  while (off + 12 <= buf.length) {
    const len = buf.readUInt32BE(off);
    const type = buf.toString('ascii', off + 4, off + 8);
    const data = buf.subarray(off + 8, off + 8 + len);
    if (type === 'IHDR') {
      ihdr = {
        w: data.readUInt32BE(0),
        h: data.readUInt32BE(4),
        bit: data[8],
        col: data[9],
        interlace: data[12],
      };
    } else if (type === 'IDAT') {
      idats.push(data);
    } else if (type === 'IEND') {
      break;
    }
    off += 12 + len;
  }
  if (!ihdr || ihdr.bit !== 8 || ihdr.interlace !== 0 || (ihdr.col !== 6 && ihdr.col !== 2)) {
    throw new Error(`Unsupported PNG format for ${label}: ${JSON.stringify(ihdr)}`);
  }
  const bpp = ihdr.col === 6 ? 4 : 3;
  const raw = zlib.inflateSync(Buffer.concat(idats));
  const w = ihdr.w;
  const h = ihdr.h;
  const srcStride = w * bpp;
  const unfiltered = Buffer.alloc(srcStride * h);
  for (let y = 0; y < h; y++) {
    const filter = raw[y * (srcStride + 1)];
    const rowStart = y * (srcStride + 1) + 1;
    const dstStart = y * srcStride;
    for (let x = 0; x < srcStride; x++) {
      const c = raw[rowStart + x];
      const a = x >= bpp ? unfiltered[dstStart + x - bpp] : 0;
      const b = y > 0 ? unfiltered[dstStart - srcStride + x] : 0;
      const d = (x >= bpp && y > 0) ? unfiltered[dstStart - srcStride + x - bpp] : 0;
      let val = c;
      if (filter === 1) val = (c + a) & 255;
      else if (filter === 2) val = (c + b) & 255;
      else if (filter === 3) val = (c + ((a + b) >> 1)) & 255;
      else if (filter === 4) {
        const p = a + b - d;
        const pa = Math.abs(p - a);
        const pb = Math.abs(p - b);
        const pc = Math.abs(p - d);
        val = (c + (pa <= pb && pa <= pc ? a : (pb <= pc ? b : d))) & 255;
      }
      unfiltered[dstStart + x] = val;
    }
  }
  if (bpp === 4) {
    return { w, h, data: unfiltered };
  }
  const rgba = Buffer.alloc(w * h * 4);
  for (let i = 0, j = 0; i < unfiltered.length; i += 3, j += 4) {
    rgba[j] = unfiltered[i];
    rgba[j + 1] = unfiltered[i + 1];
    rgba[j + 2] = unfiltered[i + 2];
    rgba[j + 3] = 255;
  }
  return { w, h, data: rgba };
}

// ---------- 下载与缓存 ----------

async function fetchWithMirrors(fileName) {
  const cachedPath = path.join(CACHE_DIR, fileName);
  if (fs.existsSync(cachedPath)) {
    const buf = fs.readFileSync(cachedPath);
    try {
      return decodePng(buf, fileName);
    } catch (_) {
      fs.unlinkSync(cachedPath);
    }
  }
  let lastErr = null;
  for (const base of MIRRORS) {
    const url = base + fileName;
    for (let attempt = 1; attempt <= 2; attempt++) {
      try {
        const res = await fetch(url, { signal: AbortSignal.timeout(15000) });
        if (!res.ok) throw new Error(`HTTP ${res.status}`);
        const buf = Buffer.from(await res.arrayBuffer());
        const img = decodePng(buf, fileName);
        fs.mkdirSync(CACHE_DIR, { recursive: true });
        fs.writeFileSync(cachedPath, buf);
        return img;
      } catch (err) {
        lastErr = err;
      }
    }
  }
  throw new Error(`Failed to fetch ${fileName} from all mirrors: ${lastErr && lastErr.message}`);
}

// ---------- 图像合成与高质量降采样 ----------

function alphaBlendPixel(dst, di, sr, sg, sb, sa) {
  if (sa <= 0) return;
  if (sa >= 255) {
    dst[di] = sr;
    dst[di + 1] = sg;
    dst[di + 2] = sb;
    dst[di + 3] = 255;
    return;
  }
  const a = sa / 255;
  const inv = 1 - a;
  dst[di] = Math.round(sr * a + dst[di] * inv);
  dst[di + 1] = Math.round(sg * a + dst[di + 1] * inv);
  dst[di + 2] = Math.round(sb * a + dst[di + 2] * inv);
  dst[di + 3] = Math.min(255, Math.round(sa + dst[di + 3] * inv));
}

/** 将 overlay (600x800) 合成在 base (600x800) 之上，并用稳固边缘底色填满圆角外缘，消除 3D cutout 缺角。 */
function compositeTile(baseImg, overlayImg, cornerBackingColor) {
  const { w, h } = baseImg;
  const out = Buffer.alloc(w * h * 4);
  for (let i = 0; i < w * h * 4; i += 4) {
    out[i] = cornerBackingColor[0];
    out[i + 1] = cornerBackingColor[1];
    out[i + 2] = cornerBackingColor[2];
    out[i + 3] = 255;
    alphaBlendPixel(out, i, baseImg.data[i], baseImg.data[i + 1], baseImg.data[i + 2], baseImg.data[i + 3]);
    if (overlayImg) {
      alphaBlendPixel(out, i, overlayImg.data[i], overlayImg.data[i + 1], overlayImg.data[i + 2], overlayImg.data[i + 3]);
    }
  }
  return { w, h, data: out };
}

/** 区域平均（box filter）降采样到 dstW x dstH。 */
function resampleArea(src, dstW, dstH) {
  const out = Buffer.alloc(dstW * dstH * 4);
  const scaleX = src.w / dstW;
  const scaleY = src.h / dstH;
  for (let dy = 0; dy < dstH; dy++) {
    const sy0 = dy * scaleY;
    const sy1 = (dy + 1) * scaleY;
    const iy0 = Math.floor(sy0);
    const iy1 = Math.min(src.h - 1, Math.floor(sy1));
    for (let dx = 0; dx < dstW; dx++) {
      const sx0 = dx * scaleX;
      const sx1 = (dx + 1) * scaleX;
      const ix0 = Math.floor(sx0);
      const ix1 = Math.min(src.w - 1, Math.floor(sx1));
      let r = 0, g = 0, b = 0, a = 0, wSum = 0;
      for (let sy = iy0; sy <= iy1; sy++) {
        const wy = Math.min(sy + 1, sy1) - Math.max(sy, sy0);
        if (wy <= 0) continue;
        for (let sx = ix0; sx <= ix1; sx++) {
          const wx = Math.min(sx + 1, sx1) - Math.max(sx, sx0);
          if (wx <= 0) continue;
          const weight = wx * wy;
          const si = (sy * src.w + sx) * 4;
          r += src.data[si] * weight;
          g += src.data[si + 1] * weight;
          b += src.data[si + 2] * weight;
          a += src.data[si + 3] * weight;
          wSum += weight;
        }
      }
      const di = (dy * dstW + dx) * 4;
      if (wSum > 0) {
        out[di] = Math.round(r / wSum);
        out[di + 1] = Math.round(g / wSum);
        out[di + 2] = Math.round(b / wSum);
        out[di + 3] = Math.round(a / wSum);
      }
    }
  }
  return { w: dstW, h: dstH, data: out };
}

class Canvas {
  constructor(w, h) {
    this.w = w;
    this.h = h;
    this.data = Buffer.alloc(w * h * 4, 0);
  }
  fill(col) {
    for (let i = 0; i < this.data.length; i += 4) {
      this.data[i] = col[0];
      this.data[i + 1] = col[1];
      this.data[i + 2] = col[2];
      this.data[i + 3] = col[3] !== undefined ? col[3] : 255;
    }
  }
  blendPx(x, y, col, alphaOverride) {
    if (x < 0 || y < 0 || x >= this.w || y >= this.h) return;
    const i = (y * this.w + x) * 4;
    const a = alphaOverride !== undefined ? alphaOverride : (col[3] !== undefined ? col[3] : 255);
    alphaBlendPixel(this.data, i, col[0], col[1], col[2], a);
  }
  rect(x, y, w, h, col) {
    const x0 = Math.max(0, Math.floor(x));
    const y0 = Math.max(0, Math.floor(y));
    const x1 = Math.min(this.w, Math.ceil(x + w));
    const y1 = Math.min(this.h, Math.ceil(y + h));
    for (let py = y0; py < y1; py++) {
      for (let px = x0; px < x1; px++) {
        this.blendPx(px, py, col);
      }
    }
  }
  disc(cx, cy, r, col) {
    const x0 = Math.max(0, Math.floor(cx - r - 1));
    const y0 = Math.max(0, Math.floor(cy - r - 1));
    const x1 = Math.min(this.w - 1, Math.ceil(cx + r + 1));
    const y1 = Math.min(this.h - 1, Math.ceil(cy + r + 1));
    const baseA = col[3] !== undefined ? col[3] : 255;
    for (let py = y0; py <= y1; py++) {
      for (let px = x0; px <= x1; px++) {
        const d = Math.hypot(px + 0.5 - cx, py + 0.5 - cy);
        const cov = Math.max(0, Math.min(1, r + 0.6 - d));
        if (cov > 0) this.blendPx(px, py, col, Math.round(baseA * cov));
      }
    }
  }
  ring(cx, cy, rOuter, rInner, col) {
    const x0 = Math.max(0, Math.floor(cx - rOuter - 1));
    const y0 = Math.max(0, Math.floor(cy - rOuter - 1));
    const x1 = Math.min(this.w - 1, Math.ceil(cx + rOuter + 1));
    const y1 = Math.min(this.h - 1, Math.ceil(cy + rOuter + 1));
    const baseA = col[3] !== undefined ? col[3] : 255;
    for (let py = y0; py <= y1; py++) {
      for (let px = x0; px <= x1; px++) {
        const d = Math.hypot(px + 0.5 - cx, py + 0.5 - cy);
        const cov = Math.max(0, Math.min(1, rOuter + 0.6 - d)) * Math.max(0, Math.min(1, d - rInner + 0.6));
        if (cov > 0) this.blendPx(px, py, col, Math.round(baseA * cov));
      }
    }
  }
  capsule(x1, y1, x2, y2, r, col) {
    const xMin = Math.max(0, Math.floor(Math.min(x1, x2) - r - 1));
    const yMin = Math.max(0, Math.floor(Math.min(y1, y2) - r - 1));
    const xMax = Math.min(this.w - 1, Math.ceil(Math.max(x1, x2) + r + 1));
    const yMax = Math.min(this.h - 1, Math.ceil(Math.max(y1, y2) + r + 1));
    const vx = x2 - x1, vy = y2 - y1;
    const len2 = vx * vx + vy * vy || 1;
    const baseA = col[3] !== undefined ? col[3] : 255;
    for (let py = yMin; py <= yMax; py++) {
      for (let px = xMin; px <= xMax; px++) {
        const wx = px + 0.5 - x1, wy = py + 0.5 - y1;
        const t = Math.max(0, Math.min(1, (wx * vx + wy * vy) / len2));
        const d = Math.hypot(wx - vx * t, wy - vy * t);
        const cov = Math.max(0, Math.min(1, r + 0.6 - d));
        if (cov > 0) this.blendPx(px, py, col, Math.round(baseA * cov));
      }
    }
  }
  ellipse(cx, cy, rx, ry, angleRad, col) {
    const rm = Math.max(rx, ry) + 2;
    const x0 = Math.max(0, Math.floor(cx - rm));
    const y0 = Math.max(0, Math.floor(cy - rm));
    const x1 = Math.min(this.w - 1, Math.ceil(cx + rm));
    const y1 = Math.min(this.h - 1, Math.ceil(cy + rm));
    const c = Math.cos(-angleRad), s = Math.sin(-angleRad);
    const baseA = col[3] !== undefined ? col[3] : 255;
    for (let py = y0; py <= y1; py++) {
      for (let px = x0; px <= x1; px++) {
        const dx = px + 0.5 - cx, dy = py + 0.5 - cy;
        const lx = (dx * c - dy * s) / rx;
        const ly = (dx * s + dy * c) / ry;
        const d = Math.hypot(lx, ly);
        const grad = Math.min(rx, ry);
        const cov = Math.max(0, Math.min(1, (1 - d) * grad + 0.6));
        if (cov > 0) this.blendPx(px, py, col, Math.round(baseA * cov));
      }
    }
  }
}

/** 写入图集某一格（128x128），外圈 2px 做边缘延展防止 UV 双线性采样渗色。 */
function blitCell(atlas, colCount, cellSize, cellIdx, srcImg) {
  const cellCol = cellIdx % colCount;
  const cellRow = Math.floor(cellIdx / colCount);
  const ox = cellCol * cellSize;
  const oy = cellRow * cellSize;
  const pad = 2;
  const inner = cellSize - pad * 2;
  const fitted = (srcImg.w === inner && srcImg.h === inner) ? srcImg : resampleArea(srcImg, inner, inner);
  for (let y = 0; y < cellSize; y++) {
    const sy = Math.max(0, Math.min(inner - 1, y - pad));
    for (let x = 0; x < cellSize; x++) {
      const sx = Math.max(0, Math.min(inner - 1, x - pad));
      const si = (sy * inner + sx) * 4;
      const di = ((oy + y) * atlas.w + (ox + x)) * 4;
      atlas.data[di] = fitted.data[si];
      atlas.data[di + 1] = fitted.data[si + 1];
      atlas.data[di + 2] = fitted.data[si + 2];
      atlas.data[di + 3] = fitted.data[si + 3];
    }
  }
}

/** 在正方形 128x128 单元格中直接绘制非牌面材质（无需 2px 缩放留边）。 */
function blitExactCell(atlas, colCount, cellSize, cellIdx, img128) {
  const cellCol = cellIdx % colCount;
  const cellRow = Math.floor(cellIdx / colCount);
  const ox = cellCol * cellSize;
  const oy = cellRow * cellSize;
  for (let y = 0; y < cellSize; y++) {
    for (let x = 0; x < cellSize; x++) {
      const si = (y * cellSize + x) * 4;
      const di = ((oy + y) * atlas.w + (ox + x)) * 4;
      atlas.data[di] = img128.data[si];
      atlas.data[di + 1] = img128.data[si + 1];
      atlas.data[di + 2] = img128.data[si + 2];
      atlas.data[di + 3] = img128.data[si + 3];
    }
  }
}

// ---------- 8 张高清花牌绘制（在 600x800 透明叠加层上绘制后再合成到 Front.png） ----------

// 微型高可读笔画集合（坐标归一化到 [0..1]），用于在花牌右上角刻上优雅小楷印章文字
const FLOWER_STROKES = {
  0: [ // 春
    [[0.22,0.20],[0.78,0.20]], [[0.26,0.34],[0.74,0.34]], [[0.14,0.49],[0.86,0.49]],
    [[0.50,0.10],[0.46,0.44],[0.20,0.68]], [[0.52,0.42],[0.84,0.66]],
    [[0.34,0.60],[0.34,0.90]], [[0.34,0.60],[0.66,0.60],[0.66,0.90]], [[0.34,0.74],[0.66,0.74]], [[0.34,0.88],[0.66,0.88]],
  ],
  1: [ // 夏
    [[0.18,0.16],[0.82,0.16]], [[0.50,0.16],[0.46,0.28]],
    [[0.30,0.28],[0.70,0.28],[0.70,0.56],[0.30,0.56],[0.30,0.28]],
    [[0.30,0.37],[0.70,0.37]], [[0.30,0.46],[0.70,0.46]],
    [[0.44,0.57],[0.24,0.76]], [[0.40,0.64],[0.68,0.64],[0.26,0.90]], [[0.36,0.72],[0.80,0.90]],
  ],
  2: [ // 秋
    [[0.42,0.14],[0.20,0.24]], [[0.14,0.42],[0.48,0.42]], [[0.32,0.22],[0.32,0.90]],
    [[0.32,0.44],[0.14,0.72]], [[0.32,0.48],[0.46,0.64]],
    [[0.66,0.16],[0.66,0.56],[0.50,0.88]], [[0.52,0.36],[0.56,0.50]], [[0.84,0.34],[0.74,0.50]], [[0.66,0.56],[0.88,0.88]],
  ],
  3: [ // 冬
    [[0.44,0.14],[0.22,0.46]], [[0.38,0.26],[0.70,0.26],[0.20,0.66]], [[0.34,0.34],[0.84,0.64]],
    [[0.46,0.66],[0.56,0.74]], [[0.42,0.80],[0.60,0.90]],
  ],
  4: [ // 梅
    [[0.14,0.26],[0.30,0.34]], [[0.14,0.48],[0.28,0.56]], [[0.18,0.86],[0.30,0.64]],
    [[0.48,0.12],[0.38,0.32]], [[0.46,0.22],[0.84,0.22]],
    [[0.44,0.36],[0.80,0.36],[0.74,0.86],[0.62,0.86]], [[0.44,0.36],[0.38,0.72],[0.86,0.72]], [[0.62,0.36],[0.58,0.72]],
  ],
  5: [ // 兰
    [[0.34,0.16],[0.42,0.30]], [[0.68,0.14],[0.58,0.30]],
    [[0.22,0.36],[0.78,0.36]], [[0.28,0.58],[0.72,0.58]], [[0.14,0.84],[0.86,0.84]],
  ],
  6: [ // 竹
    [[0.32,0.16],[0.20,0.48]], [[0.28,0.32],[0.48,0.32]], [[0.36,0.32],[0.36,0.86]],
    [[0.66,0.16],[0.54,0.48]], [[0.62,0.32],[0.84,0.32]], [[0.72,0.32],[0.72,0.88],[0.60,0.86]],
  ],
  7: [ // 菊
    [[0.18,0.24],[0.82,0.24]], [[0.36,0.14],[0.36,0.34]], [[0.64,0.14],[0.64,0.34]],
    [[0.30,0.38],[0.20,0.54]], [[0.30,0.44],[0.80,0.44],[0.78,0.86],[0.66,0.86]],
    [[0.26,0.58],[0.64,0.58]], [[0.46,0.48],[0.46,0.84]], [[0.46,0.60],[0.24,0.80]], [[0.46,0.62],[0.64,0.76]],
  ],
};

function drawSealTag(c, idx, sealColor) {
  const bx = 438, by = 112, bw = 82, bh = 88;
  c.rect(bx, by, bw, bh, [246, 240, 232, 240]);
  c.capsule(bx + 4, by + 4, bx + bw - 4, by + 4, 3, sealColor);
  c.capsule(bx + bw - 4, by + 4, bx + bw - 4, by + bh - 4, 3, sealColor);
  c.capsule(bx + bw - 4, by + bh - 4, bx + 4, by + bh - 4, 3, sealColor);
  c.capsule(bx + 4, by + bh - 4, bx + 4, by + 4, 3, sealColor);
  const strokes = FLOWER_STROKES[idx];
  for (const poly of strokes) {
    for (let i = 0; i < poly.length - 1; i++) {
      const p0 = poly[i], p1 = poly[i + 1];
      c.capsule(
        bx + 12 + p0[0] * (bw - 24), by + 12 + p0[1] * (bh - 24),
        bx + 12 + p1[0] * (bw - 24), by + 12 + p1[1] * (bh - 24),
        4.2, sealColor
      );
    }
  }
}

function makeFlowerOverlay(idx) {
  const c = new Canvas(600, 800);
  // 精致内框线
  const frameCol = idx < 4 ? [178, 122, 46, 200] : [48, 118, 84, 200];
  c.capsule(68, 72, 532, 72, 4, frameCol);
  c.capsule(532, 72, 532, 728, 4, frameCol);
  c.capsule(532, 728, 68, 728, 4, frameCol);
  c.capsule(68, 728, 68, 72, 4, frameCol);

  if (idx === 0) { // 春：嫩枝新芽 + 暖阳 + 桃花朵
    c.disc(200, 220, 62, [238, 174, 52, 235]);
    c.capsule(160, 630, 380, 280, 14, [106, 72, 44, 255]);
    c.capsule(280, 460, 420, 400, 10, [106, 72, 44, 255]);
    for (const [fx, fy, fr] of [[380, 270, 34], [250, 430, 30], [435, 395, 28]]) {
      for (let k = 0; k < 5; k++) {
        const a = (k * Math.PI * 2) / 5;
        c.disc(fx + Math.cos(a) * fr, fy + Math.sin(a) * fr, fr * 0.62, [236, 102, 134, 255]);
      }
      c.disc(fx, fy, fr * 0.42, [252, 214, 78, 255]);
    }
    c.ellipse(225, 535, 48, 22, -0.5, [62, 168, 86, 255]);
    c.ellipse(325, 330, 44, 20, 0.4, [62, 168, 86, 255]);
    drawSealTag(c, 0, [196, 52, 48, 255]);
  } else if (idx === 1) { // 夏：红莲荷叶 + 水波
    c.capsule(120, 620, 480, 620, 9, [48, 132, 198, 240]);
    c.capsule(160, 665, 440, 665, 7, [48, 132, 198, 200]);
    c.ellipse(300, 560, 145, 48, 0, [42, 148, 76, 255]);
    c.ellipse(300, 550, 118, 36, 0, [68, 178, 96, 255]);
    // 莲花瓣
    for (const ang of [-0.65, -0.32, 0.32, 0.65, 0]) {
      c.ellipse(300 + Math.sin(ang) * 90, 370 + Math.abs(ang) * 28, 46, 118, ang, ang === 0 ? [232, 58, 92, 255] : [244, 108, 138, 255]);
    }
    c.disc(300, 420, 34, [246, 204, 62, 255]);
    drawSealTag(c, 1, [196, 52, 48, 255]);
  } else if (idx === 2) { // 秋：红枫叶 + 金月
    c.disc(210, 225, 68, [238, 188, 62, 235]);
    c.disc(236, 212, 58, [245, 240, 235, 255]);
    c.capsule(305, 520, 305, 675, 11, [142, 62, 34, 255]);
    for (const [ang, len] of [[-1.0, 140], [-0.5, 165], [0, 185], [0.5, 165], [1.0, 140]]) {
      c.ellipse(305 + Math.sin(ang) * len * 0.55, 440 - Math.cos(ang) * len * 0.55, 42, len * 0.58, ang, [214, 66, 36, 255]);
    }
    c.disc(305, 445, 55, [214, 66, 36, 255]);
    drawSealTag(c, 2, [196, 52, 48, 255]);
  } else if (idx === 3) { // 冬：冰晶雪花
    const col = [46, 126, 204, 255];
    const col2 = [110, 182, 236, 255];
    for (let k = 0; k < 3; k++) {
      const a = (k * Math.PI) / 3;
      const dx = Math.cos(a) * 165, dy = Math.sin(a) * 165;
      c.capsule(300 - dx, 425 - dy, 300 + dx, 425 + dy, 13, col);
    }
    for (let k = 0; k < 6; k++) {
      const a = (k * Math.PI) / 3;
      const bx = 300 + Math.cos(a) * 112, by = 425 + Math.sin(a) * 112;
      c.capsule(bx, by, bx + Math.cos(a + 0.65) * 58, by + Math.sin(a + 0.65) * 58, 10, col2);
      c.capsule(bx, by, bx + Math.cos(a - 0.65) * 58, by + Math.sin(a - 0.65) * 58, 10, col2);
    }
    c.ring(300, 425, 62, 44, col);
    c.disc(300, 425, 22, col2);
    drawSealTag(c, 3, [38, 102, 178, 255]);
  } else if (idx === 4) { // 梅：傲雪红梅枝
    c.capsule(140, 660, 425, 250, 14, [82, 54, 42, 255]);
    c.capsule(285, 440, 170, 325, 10, [82, 54, 42, 255]);
    for (const [fx, fy, fr] of [[390, 290, 42], [220, 345, 36], [300, 505, 46]]) {
      for (let k = 0; k < 5; k++) {
        const a = (k * Math.PI * 2) / 5 - 0.3;
        c.disc(fx + Math.cos(a) * fr * 0.95, fy + Math.sin(a) * fr * 0.95, fr * 0.56, [206, 44, 72, 255]);
      }
      c.disc(fx, fy, fr * 0.34, [248, 212, 68, 255]);
    }
    drawSealTag(c, 4, [196, 52, 48, 255]);
  } else if (idx === 5) { // 兰：幽谷青紫兰草
    for (const ang of [-0.55, -0.22, 0.25, 0.58]) {
      c.ellipse(300 + Math.sin(ang) * 90, 525, 22, 168, ang * 1.1, [44, 138, 72, 255]);
    }
    for (const [fx, fy] of [[245, 275], [355, 340]]) {
      for (let k = 0; k < 5; k++) {
        const a = (k * Math.PI * 2) / 5;
        c.ellipse(fx + Math.cos(a) * 34, fy + Math.sin(a) * 34, 16, 42, a + Math.PI / 2, [126, 66, 178, 255]);
      }
      c.disc(fx, fy, 15, [242, 206, 78, 255]);
    }
    drawSealTag(c, 5, [108, 48, 156, 255]);
  } else if (idx === 6) { // 竹：双竿翠竹
    for (const bx of [235, 365]) {
      for (const [y0, y1] of [[180, 320], [338, 490], [508, 670]]) {
        c.capsule(bx, y0, bx, y1, 18, [38, 146, 74, 255]);
        c.capsule(bx - 22, y1 + 8, bx + 22, y1 + 8, 5, [22, 104, 48, 255]);
      }
    }
    c.ellipse(175, 270, 56, 16, -0.45, [48, 164, 86, 255]);
    c.ellipse(430, 390, 58, 16, 0.45, [48, 164, 86, 255]);
    c.ellipse(295, 250, 52, 15, 0.4, [48, 164, 86, 255]);
    drawSealTag(c, 6, [34, 128, 64, 255]);
  } else { // 菊：金秋寿菊
    c.capsule(300, 440, 300, 680, 12, [46, 134, 68, 255]);
    c.ellipse(235, 575, 48, 22, -0.45, [46, 134, 68, 255]);
    c.ellipse(365, 550, 48, 22, 0.45, [46, 134, 68, 255]);
    for (let k = 0; k < 12; k++) {
      const a = (k * Math.PI * 2) / 12;
      c.ellipse(300 + Math.cos(a) * 95, 365 + Math.sin(a) * 95, 22, 72, a + Math.PI / 2, [238, 168, 34, 255]);
    }
    for (let k = 0; k < 8; k++) {
      const a = (k * Math.PI * 2) / 8 + 0.2;
      c.ellipse(300 + Math.cos(a) * 54, 365 + Math.sin(a) * 54, 18, 48, a + Math.PI / 2, [252, 206, 62, 255]);
    }
    c.disc(300, 365, 28, [202, 114, 24, 255]);
    drawSealTag(c, 7, [186, 114, 24, 255]);
  }
  return c;
}

// ---------- 图集扩展材质（128x128 直接绘制） ----------

function makeJadeBack128() {
  const c = new Canvas(128, 128);
  // 翡翠竹青麻将牌背：外缘倒角渐变 + 细腻玉质光泽 + 暗绿内框线
  for (let y = 0; y < 128; y++) {
    for (let x = 0; x < 128; x++) {
      const edge = Math.min(x, 127 - x, y, 127 - y);
      const bevel = edge < 8 ? (0.84 + edge * 0.02) : 1.0;
      const diag = Math.sin((x + y) * 0.05) * 4.5;
      const n = ((Math.sin(x * 11.7 + y * 53.3) * 19453.1) % 1 + 1) % 1;
      const grain = (n - 0.5) * 6;
      const di = (y * 128 + x) * 4;
      c.data[di] = Math.max(12, Math.min(255, Math.round((24 + diag + grain) * bevel)));
      c.data[di + 1] = Math.max(40, Math.min(255, Math.round((132 + diag + grain) * bevel)));
      c.data[di + 2] = Math.max(28, Math.min(255, Math.round((86 + diag + grain) * bevel)));
      c.data[di + 3] = 255;
    }
  }
  c.rect(10, 10, 108, 2, [18, 92, 58, 255]);
  c.rect(10, 116, 108, 2, [18, 92, 58, 255]);
  c.rect(10, 10, 2, 108, [18, 92, 58, 255]);
  c.rect(116, 10, 2, 108, [18, 92, 58, 255]);
  return c;
}

function makeSideTile128() {
  const c = new Canvas(128, 128);
  // 象牙白牌身侧面：细腻柔和玉白光泽与边缘柔阴影
  for (let y = 0; y < 128; y++) {
    const shadeY = 0.94 + 0.06 * Math.sin((y / 128) * Math.PI);
    for (let x = 0; x < 128; x++) {
      const shadeX = (x < 6 || x > 121) ? 0.93 : 1.0;
      const s = shadeY * shadeX;
      const di = (y * 128 + x) * 4;
      c.data[di] = Math.round(244 * s);
      c.data[di + 1] = Math.round(238 * s);
      c.data[di + 2] = Math.round(227 * s);
      c.data[di + 3] = 255;
    }
  }
  return c;
}

function makeFelt128() {
  const c = new Canvas(128, 128);
  // 高级编织绿绒布：细腻织物噪点 + 柔和渐晕 + 极细香槟金边框点缀
  for (let y = 0; y < 128; y++) {
    for (let x = 0; x < 128; x++) {
      const n = ((Math.sin(x * 12.9898 + y * 78.233) * 43758.5453) % 1 + 1) % 1;
      const weave = (((x + y) & 1) ? 3 : -3) + (((x * 3 + y) & 3) === 0 ? 2 : 0);
      const dist = Math.hypot((x - 63.5) / 64, (y - 63.5) / 64);
      const vig = Math.max(0.78, 1.0 - 0.14 * dist);
      const d = Math.round((n - 0.5) * 12 + weave);
      const di = (y * 128 + x) * 4;
      c.data[di] = Math.max(8, Math.min(255, Math.round((24 + d) * vig)));
      c.data[di + 1] = Math.max(20, Math.min(255, Math.round((106 + d) * vig)));
      c.data[di + 2] = Math.max(12, Math.min(255, Math.round((58 + d) * vig)));
      c.data[di + 3] = 255;
    }
  }
  // 内嵌细金线饰边
  c.rect(4, 4, 120, 1, [196, 168, 92, 185]);
  c.rect(4, 123, 120, 1, [196, 168, 92, 185]);
  c.rect(4, 4, 1, 120, [196, 168, 92, 185]);
  c.rect(123, 4, 1, 120, [196, 168, 92, 185]);
  return c;
}

function makeWood128() {
  const c = new Canvas(128, 128);
  // 深红木/黑胡桃木纹：真实纵向木纹脉络 + 边角柔暗影 + 清漆高光
  for (let y = 0; y < 128; y++) {
    for (let x = 0; x < 128; x++) {
      const wave = Math.sin(x * 0.22 + Math.sin(y * 0.06) * 2.1) * 13;
      const pore = Math.sin(x * 1.15 + y * 0.08) * 5;
      const edge = Math.min(x, 127 - x, y, 127 - y);
      const rim = edge < 5 ? 0.78 + edge * 0.044 : (edge < 8 ? 1.07 : 1.0);
      const di = (y * 128 + x) * 4;
      c.data[di] = Math.max(22, Math.min(255, Math.round((86 + wave + pore) * rim)));
      c.data[di + 1] = Math.max(12, Math.min(255, Math.round((44 + wave * 0.58 + pore * 0.5) * rim)));
      c.data[di + 2] = Math.max(8, Math.min(255, Math.round((27 + wave * 0.36 + pore * 0.3) * rim)));
      c.data[di + 3] = 255;
    }
  }
  return c;
}

function makeConsole128() {
  const c = new Canvas(128, 128);
  // 深色亚克力钢琴黑控制台：对角柔和镜面反光 + 精密切边暗框
  for (let y = 0; y < 128; y++) {
    for (let x = 0; x < 128; x++) {
      const edge = (x < 5 || x >= 123 || y < 5 || y >= 123) ? -14 : 0;
      const diag = Math.exp(-Math.pow((x * 0.75 + y * 0.55 - 88) / 28, 2)) * 18;
      const g = Math.max(12, Math.min(255, Math.round(28 + diag + edge)));
      const di = (y * 128 + x) * 4;
      c.data[di] = g;
      c.data[di + 1] = g + 4;
      c.data[di + 2] = g + 9;
      c.data[di + 3] = 255;
    }
  }
  c.rect(5, 5, 118, 2, [132, 114, 72, 220]);
  c.rect(5, 121, 118, 2, [132, 114, 72, 220]);
  c.rect(5, 5, 2, 118, [132, 114, 72, 220]);
  c.rect(121, 5, 2, 118, [132, 114, 72, 220]);
  return c;
}

function makeBrass128() {
  const c = new Canvas(128, 128);
  // 拉丝香槟金/黄铜金属：横向拉丝高光 + 金属明暗渐变
  for (let y = 0; y < 128; y++) {
    for (let x = 0; x < 128; x++) {
      const brush = Math.sin(y * 1.45) * 6 + ((Math.sin(x * 3.1 + y * 29.7) * 999) % 1) * 5;
      const sheen = Math.sin((x / 128) * Math.PI) * 18;
      const di = (y * 128 + x) * 4;
      c.data[di] = Math.max(40, Math.min(255, Math.round(196 + brush + sheen)));
      c.data[di + 1] = Math.max(30, Math.min(255, Math.round(160 + brush * 0.85 + sheen * 0.85)));
      c.data[di + 2] = Math.max(20, Math.min(255, Math.round(86 + brush * 0.5 + sheen * 0.45)));
      c.data[di + 3] = 255;
    }
  }
  return c;
}

function makeQuiltedLeather128() {
  const c = new Canvas(128, 128);
  // 豪华酒红/深咖啡菱格拉扣真皮纹理：深凹拉扣钮点、立体鼓包高光与细腻皮革毛孔
  for (let y = 0; y < 128; y++) {
    for (let x = 0; x < 128; x++) {
      const u = (((x + y) % 32) + 32) % 32 / 32;
      const v = (((x - y) % 32) + 32) % 32 / 32;
      const dKnot = Math.min(
        Math.hypot(u, v),
        Math.hypot(1 - u, v),
        Math.hypot(u, 1 - v),
        Math.hypot(1 - u, 1 - v)
      );
      const stitch = Math.min(u, 1 - u, v, 1 - v);
      const puff = Math.pow(Math.sin(u * Math.PI) * Math.sin(v * Math.PI), 0.78);
      // 上方迎光微高光 + 缝线与拉扣凹槽阴影
      const bevel = Math.cos((v - 0.5) * Math.PI) * 0.08 + (0.5 - y / 128) * 0.05;
      let shade = 0.80 + puff * 0.34 + bevel;
      if (stitch < 0.055) {
        shade *= 0.64;
      }
      if (dKnot < 0.14) {
        shade *= (0.48 + (dKnot / 0.14) * 0.36);
      }
      const n1 = ((Math.sin(x * 19.3 + y * 47.1) * 31337) % 1 + 1) % 1 - 0.5;
      const n2 = ((Math.sin(x * 61.7 + y * 13.9) * 19751) % 1 + 1) % 1 - 0.5;
      const grain = (n1 * 0.65 + n2 * 0.35) * 9;
      const di = (y * 128 + x) * 4;
      c.data[di] = Math.max(16, Math.min(255, Math.round((98 + grain) * shade)));
      c.data[di + 1] = Math.max(10, Math.min(255, Math.round((44 + grain * 0.55) * shade)));
      c.data[di + 2] = Math.max(10, Math.min(255, Math.round((38 + grain * 0.50) * shade)));
      c.data[di + 3] = 255;
    }
  }
  return c;
}

function makeAcrylicGlass128() {
  const c = new Canvas(128, 128);
  // 半透明亚克力玻璃罩：通透中心 + 边缘高光反射
  for (let y = 0; y < 128; y++) {
    for (let x = 0; x < 128; x++) {
      const edge = Math.min(x, 127 - x, y, 127 - y);
      const diag = Math.exp(-Math.pow((x - y * 0.85 - 12) / 18, 2));
      const alpha = edge < 4 ? 155 : Math.round(52 + diag * 44);
      const di = (y * 128 + x) * 4;
      c.data[di] = Math.round(170 + diag * 65);
      c.data[di + 1] = Math.round(215 + diag * 35);
      c.data[di + 2] = Math.round(235 + diag * 20);
      c.data[di + 3] = Math.min(220, alpha);
    }
  }
  return c;
}

function makeHighlightGlow128() {
  const c = new Canvas(128, 128);
  for (let y = 0; y < 128; y++) {
    for (let x = 0; x < 128; x++) {
      const edge = Math.min(x, 127 - x, y, 127 - y);
      const alpha = edge < 6 ? 210 : 55;
      const di = (y * 128 + x) * 4;
      c.data[di] = 255;
      c.data[di + 1] = 224;
      c.data[di + 2] = 104;
      c.data[di + 3] = alpha;
    }
  }
  return c;
}

function makeRiichiStick128() {
  const c = new Canvas(128, 128);
  c.fill([244, 239, 229, 255]);
  c.rect(0, 0, 128, 8, [186, 178, 166, 255]);
  c.rect(0, 120, 128, 8, [186, 178, 166, 255]);
  // 千点棒中心五点纹样：大红点 + 4 周小点
  c.disc(64, 64, 14, [208, 34, 38, 255]);
  c.disc(42, 42, 6, [208, 34, 38, 255]);
  c.disc(86, 42, 6, [208, 34, 38, 255]);
  c.disc(42, 86, 6, [208, 34, 38, 255]);
  c.disc(86, 86, 6, [208, 34, 38, 255]);
  return c;
}

function makeDealerBadge128() {
  const c = new Canvas(128, 128);
  c.fill([24, 96, 54, 255]);
  c.disc(64, 64, 56, [218, 162, 42, 255]);
  c.ring(64, 64, 54, 48, [154, 104, 18, 255]);
  // 金牌内嵌“东/庄”朱红字标
  const col = [176, 32, 28, 255];
  c.capsule(36, 42, 92, 42, 5, col);
  c.capsule(64, 28, 64, 100, 5, col);
  c.capsule(40, 54, 88, 54, 4, col);
  c.capsule(88, 54, 88, 76, 4, col);
  c.capsule(40, 54, 40, 76, 4, col);
  c.capsule(40, 65, 88, 65, 4, col);
  c.capsule(40, 76, 88, 76, 4, col);
  c.capsule(60, 78, 36, 98, 4.5, col);
  c.capsule(68, 78, 92, 98, 4.5, col);
  return c;
}

function makeDiceFace128(value) {
  const c = new Canvas(128, 128);
  c.fill([216, 206, 192, 255]);
  c.rect(6, 6, 116, 116, [246, 242, 234, 255]);
  const red = [208, 36, 40, 255];
  const black = [28, 34, 48, 255];
  const pL = 32, pC = 64, pR = 96;
  const pips = {
    1: [[pC, pC, 19, red]],
    2: [[pL, pL, 12, black], [pR, pR, 12, black]],
    3: [[pL, pL, 11, black], [pC, pC, 11, black], [pR, pR, 11, black]],
    4: [[pL, pL, 12, red], [pR, pL, 12, red], [pL, pR, 12, red], [pR, pR, 12, red]],
    5: [[pL, pL, 11, black], [pR, pL, 11, black], [pC, pC, 11, black], [pL, pR, 11, black], [pR, pR, 11, black]],
    6: [[pL, 28, 11, black], [pR, 28, 11, black], [pL, 64, 11, black], [pR, 64, 11, black], [pL, 100, 11, black], [pR, 100, 11, black]],
  };
  for (const [px, py, r, col] of pips[value]) {
    c.disc(px, py + 2, r + 1.5, [190, 182, 170, 255]);
    c.disc(px, py, r, col);
  }
  return c;
}

// ---------- 方块/物品底图 ----------

function makeBlockTextures() {
  const top = new Canvas(64, 64);
  const wood = [96, 52, 32, 255];
  const darkWood = [64, 34, 20, 255];
  top.fill([28, 112, 62, 255]);
  top.rect(0, 0, 64, 7, wood);
  top.rect(0, 57, 64, 7, wood);
  top.rect(0, 0, 7, 64, wood);
  top.rect(57, 0, 7, 64, wood);
  top.rect(7, 7, 50, 2, darkWood);
  top.rect(7, 55, 50, 2, darkWood);
  top.rect(7, 7, 2, 50, darkWood);
  top.rect(55, 7, 2, 50, darkWood);

  const side = new Canvas(64, 64);
  side.fill([88, 48, 30, 255]);
  side.rect(0, 0, 64, 6, [118, 66, 40, 255]);
  side.rect(0, 58, 64, 6, [54, 28, 18, 255]);
  side.rect(10, 20, 44, 24, [70, 36, 22, 255]);
  side.rect(24, 30, 16, 4, [196, 174, 128, 255]);

  const leg = new Canvas(64, 64);
  leg.fill([72, 38, 24, 255]);
  leg.rect(14, 0, 36, 64, [96, 54, 34, 255]);
  leg.rect(14, 56, 36, 8, [52, 56, 64, 255]);

  const item = new Canvas(64, 64);
  item.rect(8, 12, 48, 40, [96, 52, 32, 255]);
  item.rect(14, 18, 36, 28, [28, 118, 66, 255]);
  item.rect(25, 25, 14, 14, [52, 56, 64, 255]);
  item.rect(12, 52, 8, 8, [64, 34, 20, 255]);
  item.rect(44, 52, 8, 8, [64, 34, 20, 255]);

  return { top, side, leg, item };
}

async function main() {
  console.log('Fetching CC0 1.0 Mahjong tile faces from FluffyStuff/riichi-mahjong-tiles...');
  const [frontImg, backImg] = await Promise.all(BASE_FILES.map(fetchWithMirrors));
  const faceImgs = await Promise.all(TILE_FILES.map(fetchWithMirrors));

  const COLS = 8;
  const ROWS = 8;
  const CELL = 128;
  const atlas = new Canvas(COLS * CELL, ROWS * CELL);
  atlas.fill([242, 236, 226, 255]);

  const ivoryEdge = [232, 224, 212];
  for (let i = 0; i < 34; i++) {
    const comp = compositeTile(frontImg, faceImgs[i], ivoryEdge);
    blitCell(atlas, COLS, CELL, i, comp);
  }
  for (let f = 0; f < 8; f++) {
    const overlay = makeFlowerOverlay(f);
    const comp = compositeTile(frontImg, overlay, ivoryEdge);
    blitCell(atlas, COLS, CELL, 34 + f, comp);
  }

  // 42 翡翠牌背, 43 象牙牌身, 47 白板
  blitExactCell(atlas, COLS, CELL, 42, makeJadeBack128());
  blitExactCell(atlas, COLS, CELL, 43, makeSideTile128());
  blitExactCell(atlas, COLS, CELL, 44, makeFelt128());
  blitExactCell(atlas, COLS, CELL, 45, makeRiichiStick128());
  blitExactCell(atlas, COLS, CELL, 46, makeDealerBadge128());
  blitCell(atlas, COLS, CELL, 47, compositeTile(frontImg, null, ivoryEdge));

  // 48..53 骰子 1..6 点
  for (let d = 1; d <= 6; d++) {
    blitExactCell(atlas, COLS, CELL, 47 + d, makeDiceFace128(d));
  }
  // 54 红木纹, 55 亚克力控盘, 56 拉丝黄铜, 57 菱格皮质, 58 亚克力透明骰罩, 59 选中高亮光框
  blitExactCell(atlas, COLS, CELL, 54, makeWood128());
  blitExactCell(atlas, COLS, CELL, 55, makeConsole128());
  blitExactCell(atlas, COLS, CELL, 56, makeBrass128());
  blitExactCell(atlas, COLS, CELL, 57, makeQuiltedLeather128());
  blitExactCell(atlas, COLS, CELL, 58, makeAcrylicGlass128());
  blitExactCell(atlas, COLS, CELL, 59, makeHighlightGlow128());

  const atlasPath = path.join(ROOT, 'common/src/main/resources/assets/ballsports/textures/mahjong/mahjong_tiles_atlas.png');
  fs.mkdirSync(path.dirname(atlasPath), { recursive: true });
  fs.writeFileSync(atlasPath, encodePng(atlas.w, atlas.h, atlas.data));

  const blocks = makeBlockTextures();
  const blockDir = path.join(ROOT, 'common/src/main/resources/assets/ballsports/textures/block');
  const itemDir = path.join(ROOT, 'common/src/main/resources/assets/ballsports/textures/item');
  fs.writeFileSync(path.join(blockDir, 'mahjong_table_top.png'), encodePng(blocks.top.w, blocks.top.h, blocks.top.data));
  fs.writeFileSync(path.join(blockDir, 'mahjong_table_side.png'), encodePng(blocks.side.w, blocks.side.h, blocks.side.data));
  fs.writeFileSync(path.join(blockDir, 'mahjong_table_leg.png'), encodePng(blocks.leg.w, blocks.leg.h, blocks.leg.data));
  fs.writeFileSync(path.join(itemDir, 'mahjong_table.png'), encodePng(blocks.item.w, blocks.item.h, blocks.item.data));

  console.log(`Generated HD atlas: ${atlasPath} (${atlas.w}x${atlas.h}, ${fs.statSync(atlasPath).size} bytes)`);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
