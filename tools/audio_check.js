#!/usr/bin/env node
/**
 * Audio asset quality gate for assets/ballsports/sounds/.
 *
 * Checks:
 *   1. Every .ogg is valid Ogg Vorbis, strictly Mono (1ch), with positive duration.
 *   2. Sample rate limits: SFX dirs (billiards/, baseball/, sfx/) <= 48000 Hz;
 *      voice files > 12288 bytes <= 32000 Hz; short voice files <= 12288 bytes <= 48000 Hz.
 *   3. Zero duplicate SHA256 files.
 *   4. Cross-check with sounds.json: zero orphaned unreferenced .ogg and zero missing targets.
 *   5. Size and bitrate sanity guards to prevent committing uncompressed audio.
 *
 * Usage:
 *   node tools/audio_check.js [--dir <soundsDir>] [--sounds-json <path>] [--quiet]
 *
 * Note: discovers ffprobe from FFPROBE_PATH / FFPROBE_BIN / FFMPEG_DIR or system PATH.
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const { execFileSync } = require('node:child_process');

const ROOT = path.resolve(__dirname, '..');
const DEFAULT_SOUNDS_DIR = path.join(ROOT, 'common', 'src', 'main', 'resources', 'assets', 'ballsports', 'sounds');
const DEFAULT_SOUNDS_JSON = path.join(ROOT, 'common', 'src', 'main', 'resources', 'assets', 'ballsports', 'sounds.json');

const SFX_DIRS = new Set(['billiards', 'baseball', 'sfx']);
const SHORT_VOICE_LIMIT_BYTES = 12288;
const MAX_SFX_BYTES = 32768;
const WARN_SFX_BYTES = 16384;
const MAX_VOICE_BYTES = 65536;
const WARN_VOICE_BYTES = 49152;
const MAX_VOICE_AVG_KBPS = 80;
const WARN_VOICE_AVG_KBPS = 65;

function parseArgs(argv) {
  const opts = {
    dir: DEFAULT_SOUNDS_DIR,
    soundsJson: DEFAULT_SOUNDS_JSON,
    quiet: false,
  };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--dir' && i + 1 < argv.length) {
      opts.dir = path.resolve(argv[++i]);
    } else if (arg === '--sounds-json' && i + 1 < argv.length) {
      opts.soundsJson = path.resolve(argv[++i]);
    } else if (arg === '--quiet') {
      opts.quiet = true;
    } else {
      console.error('Unknown argument: ' + arg);
      process.exit(2);
    }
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

function resolveFfprobe() {
  const exe = process.platform === 'win32' ? 'ffprobe.exe' : 'ffprobe';
  for (const key of ['FFPROBE_PATH', 'FFPROBE_BIN']) {
    const val = process.env[key];
    if (val && fs.existsSync(val) && canRun(val)) return val;
  }
  if (process.env.FFMPEG_DIR) {
    const cand = path.join(process.env.FFMPEG_DIR, exe);
    if (fs.existsSync(cand) && canRun(cand)) return cand;
  }
  if (canRun('ffprobe')) return 'ffprobe';
  console.error('ffprobe not found on PATH. Set FFPROBE_PATH or FFMPEG_DIR and retry.');
  process.exit(1);
}

function walkOgg(dir, out) {
  for (const ent of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, ent.name);
    if (ent.isDirectory()) {
      walkOgg(full, out);
    } else if (ent.isFile() && ent.name.toLowerCase().endsWith('.ogg')) {
      out.push(full);
    }
  }
  return out;
}

function isSfxPath(rel) {
  const top = rel.toLowerCase().split('/')[0];
  return SFX_DIRS.has(top);
}

function probe(ffprobe, filePath) {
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
  return {
    codec: stream ? stream.codec_name : '',
    sampleRate: stream ? Number(stream.sample_rate) : 0,
    channels: stream ? Number(stream.channels) : 0,
    duration: parseFloat(fmt.duration || '0') || 0,
  };
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const ffprobe = resolveFfprobe();

  if (!fs.existsSync(opts.dir)) {
    console.error('Sounds directory not found: ' + opts.dir);
    process.exit(1);
  }

  const files = walkOgg(opts.dir, []).sort();
  const errors = [];
  const warnings = [];
  const relSet = new Set();
  const shaMap = new Map();
  let totalBytes = 0;
  let voiceCount = 0;
  let sfxCount = 0;

  for (const filePath of files) {
    const rel = path.relative(opts.dir, filePath).replace(/\\/g, '/');
    relSet.add(rel);
    const buf = fs.readFileSync(filePath);
    const bytes = buf.length;
    totalBytes += bytes;

    const sha = crypto.createHash('sha256').update(buf).digest('hex');
    if (!shaMap.has(sha)) shaMap.set(sha, []);
    shaMap.get(sha).push(rel);

    let meta;
    try {
      meta = probe(ffprobe, filePath);
    } catch (err) {
      errors.push(`[probe-fail] ${rel}: ${err.message}`);
      continue;
    }

    if (meta.codec !== 'vorbis') {
      errors.push(`[codec] ${rel}: expected vorbis, got "${meta.codec || 'unknown'}"`);
    }
    if (meta.channels !== 1) {
      errors.push(`[channels] ${rel}: expected Mono (1ch), got ${meta.channels}ch`);
    }
    if (!Number.isFinite(meta.duration) || meta.duration <= 0) {
      errors.push(`[duration] ${rel}: invalid duration ${meta.duration}`);
      continue;
    }

    const avgKbps = (bytes * 8) / meta.duration / 1000;
    const sfx = isSfxPath(rel);
    if (sfx) {
      sfxCount++;
      if (meta.sampleRate <= 0 || meta.sampleRate > 48000) {
        errors.push(`[sample-rate] ${rel}: SFX sample rate ${meta.sampleRate} Hz out of range (<=48000 Hz)`);
      }
      if (bytes > MAX_SFX_BYTES) {
        errors.push(`[size] ${rel}: SFX ${bytes} B exceeds limit ${MAX_SFX_BYTES} B`);
      } else if (bytes > WARN_SFX_BYTES) {
        warnings.push(`[size] ${rel}: SFX ${bytes} B above warning threshold ${WARN_SFX_BYTES} B`);
      }
    } else {
      voiceCount++;
      if (bytes > SHORT_VOICE_LIMIT_BYTES) {
        if (meta.sampleRate <= 0 || meta.sampleRate > 32000) {
          errors.push(`[sample-rate] ${rel}: voice >12KB must be <=32000 Hz, got ${meta.sampleRate} Hz (${bytes} B)`);
        }
        if (avgKbps > MAX_VOICE_AVG_KBPS) {
          errors.push(`[bitrate] ${rel}: voice avg bitrate ${avgKbps.toFixed(1)} kbps exceeds ${MAX_VOICE_AVG_KBPS} kbps`);
        } else if (avgKbps > WARN_VOICE_AVG_KBPS) {
          warnings.push(`[bitrate] ${rel}: voice avg bitrate ${avgKbps.toFixed(1)} kbps above ${WARN_VOICE_AVG_KBPS} kbps`);
        }
      } else if (meta.sampleRate <= 0 || meta.sampleRate > 48000) {
        errors.push(`[sample-rate] ${rel}: short voice sample rate ${meta.sampleRate} Hz out of range (<=48000 Hz)`);
      }
      if (bytes > MAX_VOICE_BYTES) {
        errors.push(`[size] ${rel}: voice ${bytes} B exceeds limit ${MAX_VOICE_BYTES} B`);
      } else if (bytes > WARN_VOICE_BYTES) {
        warnings.push(`[size] ${rel}: voice ${bytes} B above warning threshold ${WARN_VOICE_BYTES} B`);
      }
    }
  }

  for (const [sha, group] of shaMap.entries()) {
    if (group.length > 1) {
      errors.push(`[duplicate-sha256] ${sha.slice(0, 12)}: ${group.join(', ')}`);
    }
  }

  if (fs.existsSync(opts.soundsJson)) {
    let parsed;
    try {
      parsed = JSON.parse(fs.readFileSync(opts.soundsJson, 'utf8'));
    } catch (err) {
      errors.push(`[sounds.json] invalid JSON: ${err.message}`);
      parsed = null;
    }
    if (parsed && typeof parsed === 'object') {
      const referenced = new Set();
      for (const [eventName, def] of Object.entries(parsed)) {
        const list = def && Array.isArray(def.sounds) ? def.sounds : [];
        for (const entry of list) {
          const id = typeof entry === 'string' ? entry : (entry && entry.name);
          if (typeof id !== 'string') continue;
          if (!id.startsWith('ballsports:')) continue;
          const rel = id.slice('ballsports:'.length) + '.ogg';
          referenced.add(rel);
          if (!relSet.has(rel)) {
            errors.push(`[sounds.json:missing] event "${eventName}" references missing file ${rel}`);
          }
        }
      }
      for (const rel of relSet) {
        if (!referenced.has(rel)) {
          errors.push(`[sounds.json:orphan] unreferenced audio file ${rel}`);
        }
      }
    }
  } else {
    errors.push('[sounds.json] file not found: ' + opts.soundsJson);
  }

  if (!opts.quiet) {
    console.log(`=== Audio Quality Gate (audio_check): ${files.length} files (voice=${voiceCount}, sfx=${sfxCount}, total=${totalBytes} B / ${(totalBytes / 1048576).toFixed(3)} MB) ===`);
    for (const w of warnings) {
      console.log('  WARN  ' + w);
    }
  }

  if (errors.length > 0) {
    console.error(`\nFAIL: ${errors.length} audio quality issue(s) found:\n`);
    for (const e of errors) {
      console.error('  - ' + e);
    }
    process.exit(1);
  }

  if (!opts.quiet) {
    console.log(`PASS: All ${files.length} .ogg files passed Mono Vorbis, sample rate, SHA256 uniqueness, sounds.json parity, and size/bitrate checks (${warnings.length} warning(s)).`);
  }
}

main();
