#!/usr/bin/env node
/**
 * Re-encodes Ogg Vorbis audio assets in place with atomic size-reduction guarantees.
 *
 * Presets (pure re-encode: forced Mono, NO silence trimming, NO loudness normalization):
 *   voice (default): Mono, 24000 Hz, libvorbis -q:a 1.5
 *                    skips SFX dirs (billiards,baseball) and files <= 12288 bytes (12 KB)
 *   sfx            : Mono, 32000 Hz, libvorbis -q:a 2
 *                    no default dir skip, skips files <= 4096 bytes
 *
 * Usage:
 *   node tools/compress_audio.js [--dry-run] [--preset voice|sfx]
 *                                [--dir <path>] [--file <path>]
 *                                [--sample-rate <hz>] [--quality <q>]
 *                                [--min-bytes <n>] [--skip-dirs <a,b>]
 *
 * Tool discovery order:
 *   FFMPEG_PATH / FFMPEG_BIN / FFPROBE_PATH / FFPROBE_BIN / FFMPEG_DIR env vars
 *   -> system PATH -> local fallback directory if present.
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const { execFileSync } = require('node:child_process');

const ROOT = path.resolve(__dirname, '..');
const DEFAULT_SOUNDS_DIR = path.join(ROOT, 'common', 'src', 'main', 'resources', 'assets', 'ballsports', 'sounds');
const LOCAL_FALLBACK_BIN = path.join('F:\\', 'ffmpeg-9.0.2-essentials_build', 'bin');

const PRESETS = {
  voice: {
    sampleRate: 24000,
    quality: '1.5',
    minBytes: 12288,
    skipDirs: ['billiards', 'baseball'],
  },
  sfx: {
    sampleRate: 32000,
    quality: '2',
    minBytes: 4096,
    skipDirs: [],
  },
};

function usageAndExit(msg) {
  if (msg) console.error('Error: ' + msg);
  console.error('Usage: node tools/compress_audio.js [--dry-run] [--preset voice|sfx] [--dir <path>] [--file <path>] [--sample-rate <hz>] [--quality <q>] [--min-bytes <n>] [--skip-dirs <csv>]');
  process.exit(2);
}

function parseArgs(argv) {
  const opts = {
    dryRun: false,
    preset: 'voice',
    dir: null,
    file: null,
    sampleRate: null,
    quality: null,
    minBytes: null,
    skipDirs: null,
  };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--dry-run') {
      opts.dryRun = true;
    } else if (arg === '--preset' && i + 1 < argv.length) {
      opts.preset = argv[++i];
    } else if (arg === '--dir' && i + 1 < argv.length) {
      opts.dir = argv[++i];
    } else if (arg === '--file' && i + 1 < argv.length) {
      opts.file = argv[++i];
    } else if (arg === '--sample-rate' && i + 1 < argv.length) {
      opts.sampleRate = Number(argv[++i]);
    } else if (arg === '--quality' && i + 1 < argv.length) {
      opts.quality = String(argv[++i]);
    } else if (arg === '--min-bytes' && i + 1 < argv.length) {
      opts.minBytes = Number(argv[++i]);
    } else if (arg === '--skip-dirs' && i + 1 < argv.length) {
      opts.skipDirs = argv[++i].split(',').map((s) => s.trim().toLowerCase()).filter(Boolean);
    } else if (arg === '--help' || arg === '-h') {
      usageAndExit(null);
    } else {
      usageAndExit('Unknown or incomplete argument: ' + arg);
    }
  }
  if (!Object.prototype.hasOwnProperty.call(PRESETS, opts.preset)) {
    usageAndExit('Unsupported preset: ' + opts.preset + ' (expected voice or sfx)');
  }
  if (opts.dir && opts.file) {
    usageAndExit('Specify either --dir or --file, not both.');
  }
  const base = PRESETS[opts.preset];
  opts.sampleRate = opts.sampleRate != null ? opts.sampleRate : base.sampleRate;
  opts.quality = opts.quality != null ? opts.quality : base.quality;
  opts.minBytes = opts.minBytes != null ? opts.minBytes : base.minBytes;
  opts.skipDirs = opts.skipDirs != null ? opts.skipDirs : base.skipDirs.slice();
  if (!Number.isFinite(opts.sampleRate) || opts.sampleRate <= 0) {
    usageAndExit('Invalid --sample-rate');
  }
  if (!Number.isFinite(opts.minBytes) || opts.minBytes < 0) {
    usageAndExit('Invalid --min-bytes');
  }
  return opts;
}

function canRun(bin) {
  try {
    execFileSync(bin, ['-version'], { stdio: 'ignore' });
    return true;
  } catch (_) {
    return false;
  }
}

function resolveTool(toolName, envKeys) {
  const exe = process.platform === 'win32' ? toolName + '.exe' : toolName;
  for (const key of envKeys) {
    const val = process.env[key];
    if (val && fs.existsSync(val) && canRun(val)) return val;
  }
  if (process.env.FFMPEG_DIR) {
    const cand = path.join(process.env.FFMPEG_DIR, exe);
    if (fs.existsSync(cand) && canRun(cand)) return cand;
  }
  if (canRun(toolName)) return toolName;
  const fallback = path.join(LOCAL_FALLBACK_BIN, exe);
  if (fs.existsSync(fallback) && canRun(fallback)) return fallback;
  throw new Error(toolName + ' not found. Install it on PATH or set ' + envKeys[0] + ' / FFMPEG_DIR.');
}

function walkOgg(dir, out) {
  for (const ent of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, ent.name);
    if (ent.isDirectory()) {
      walkOgg(full, out);
    } else if (ent.isFile() && ent.name.toLowerCase().endsWith('.ogg') && !ent.name.endsWith('.tmp.ogg')) {
      out.push(full);
    }
  }
  return out;
}

function probeOgg(ffprobe, filePath) {
  const raw = execFileSync(ffprobe, [
    '-v', 'error',
    '-select_streams', 'a:0',
    '-show_entries', 'stream=codec_name,sample_rate,channels:format=duration',
    '-of', 'json',
    filePath,
  ], { encoding: 'utf8', maxBuffer: 1024 * 1024 });
  const parsed = JSON.parse(raw);
  const stream = parsed.streams && parsed.streams[0];
  const fmt = parsed.format || {};
  const duration = parseFloat(fmt.duration || '0');
  if (!stream || stream.codec_name !== 'vorbis' || Number(stream.channels) !== 1 || !Number.isFinite(duration) || duration <= 0) {
    return null;
  }
  return {
    codec: stream.codec_name,
    channels: Number(stream.channels),
    sampleRate: Number(stream.sample_rate),
    duration,
  };
}

function shouldSkipByDir(relPath, skipDirs) {
  if (!skipDirs.length) return false;
  const segments = relPath.toLowerCase().split('/').slice(0, -1);
  return segments.some((seg) => skipDirs.includes(seg));
}

function fmtBytes(n) {
  if (n >= 1024 * 1024) return (n / (1024 * 1024)).toFixed(3) + ' MB';
  return (n / 1024).toFixed(2) + ' KB';
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const ffmpeg = resolveTool('ffmpeg', ['FFMPEG_PATH', 'FFMPEG_BIN']);
  const ffprobe = resolveTool('ffprobe', ['FFPROBE_PATH', 'FFPROBE_BIN']);

  let baseDir;
  let files = [];
  if (opts.file) {
    const abs = path.resolve(opts.file);
    if (!fs.existsSync(abs)) usageAndExit('File not found: ' + abs);
    baseDir = path.dirname(abs);
    files = [abs];
  } else {
    baseDir = path.resolve(opts.dir || DEFAULT_SOUNDS_DIR);
    if (!fs.existsSync(baseDir)) usageAndExit('Directory not found: ' + baseDir);
    files = walkOgg(baseDir, []).sort();
  }

  console.log(`=== Audio Compression (${opts.dryRun ? 'DRY-RUN' : 'WRITE'}) | preset=${opts.preset} | Mono ${opts.sampleRate} Hz | libvorbis -q:a ${opts.quality} | min>${opts.minBytes}B | skipDirs=[${opts.skipDirs.join(',')}] ===`);

  let totalOrig = 0;
  let totalAfter = 0;
  let compressedCount = 0;
  let skippedDirCount = 0;
  let skippedSizeCount = 0;
  let keptOrigNotSmaller = 0;
  let failedCount = 0;
  let maxOrigFile = { rel: '', orig: 0, after: 0 };
  let biggestSaving = { rel: '', orig: 0, after: 0, delta: 0 };

  for (const filePath of files) {
    const rel = path.relative(baseDir, filePath).replace(/\\/g, '/');
    const origBytes = fs.statSync(filePath).size;
    totalOrig += origBytes;
    if (origBytes > maxOrigFile.orig) {
      maxOrigFile = { rel, orig: origBytes, after: origBytes };
    }

    if (!opts.file && shouldSkipByDir(rel, opts.skipDirs)) {
      skippedDirCount++;
      totalAfter += origBytes;
      continue;
    }
    if (origBytes <= opts.minBytes) {
      skippedSizeCount++;
      totalAfter += origBytes;
      continue;
    }

    const tmpPath = path.join(path.dirname(filePath), '.' + path.basename(filePath, '.ogg') + '.compress.tmp.ogg');
    try {
      execFileSync(ffmpeg, [
        '-y', '-v', 'error',
        '-i', filePath,
        '-ac', '1',
        '-ar', String(opts.sampleRate),
        '-c:a', 'libvorbis',
        '-q:a', opts.quality,
        '-vn',
        tmpPath,
      ], { stdio: 'inherit' });

      const meta = probeOgg(ffprobe, tmpPath);
      if (!meta) {
        failedCount++;
        totalAfter += origBytes;
        console.error(`  FAIL probe invalid output for ${rel} (kept original)`);
        continue;
      }
      const newBytes = fs.statSync(tmpPath).size;
      if (newBytes < origBytes) {
        const delta = origBytes - newBytes;
        if (!opts.dryRun) {
          fs.renameSync(tmpPath, filePath);
        }
        compressedCount++;
        totalAfter += newBytes;
        if (rel === maxOrigFile.rel) {
          maxOrigFile.after = newBytes;
        }
        if (delta > biggestSaving.delta) {
          biggestSaving = { rel, orig: origBytes, after: newBytes, delta };
        }
      } else {
        keptOrigNotSmaller++;
        totalAfter += origBytes;
        console.log(`  KEEP ${rel}: new=${newBytes}B >= orig=${origBytes}B`);
      }
    } catch (err) {
      failedCount++;
      totalAfter += origBytes;
      console.error(`  FAIL ${rel}: ${err.message}`);
    } finally {
      if (fs.existsSync(tmpPath)) {
        try { fs.unlinkSync(tmpPath); } catch (_) {}
      }
    }
  }

  const saved = totalOrig - totalAfter;
  const pct = totalOrig > 0 ? ((saved / totalOrig) * 100).toFixed(2) : '0.00';
  console.log(`Total files      : ${files.length}`);
  console.log(`Compressed       : ${compressedCount}`);
  console.log(`Skipped (dir)    : ${skippedDirCount}`);
  console.log(`Skipped (<=min)  : ${skippedSizeCount}`);
  console.log(`Kept (not smaller): ${keptOrigNotSmaller}`);
  console.log(`Failed           : ${failedCount}`);
  console.log(`Total size       : ${totalOrig} B (${fmtBytes(totalOrig)}) -> ${totalAfter} B (${fmtBytes(totalAfter)}) | saved ${saved} B (${fmtBytes(saved)}, -${pct}%)`);
  if (maxOrigFile.rel) {
    console.log(`Largest original : ${maxOrigFile.rel} (${maxOrigFile.orig} B -> ${maxOrigFile.after} B)`);
  }
  if (biggestSaving.rel) {
    const bp = ((biggestSaving.delta / biggestSaving.orig) * 100).toFixed(1);
    console.log(`Largest saving   : ${biggestSaving.rel} (${biggestSaving.orig} B -> ${biggestSaving.after} B, -${biggestSaving.delta} B / -${bp}%)`);
  }

  if (failedCount > 0) {
    process.exit(1);
  }
}

main();
