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
 * Parses a single Vorbis stream directly from the bytes already read for hashing.
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');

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

// Ogg uses the non-reflected CRC-32 polynomial, with the checksum field zeroed.
const oggCrc = Uint32Array.from({ length: 256 }, (_, byte) => {
  let crc = byte << 24;
  for (let i = 0; i < 8; i++) crc = (crc << 1) ^ (crc < 0 ? 0x04c11db7 : 0);
  return crc;
});

function probe(buf) {
  let page = 0, sequence = 0, packets = 0, samples = 0;
  let channels, sampleRate, serial, continued = false, eos = false;
  while (page < buf.length) {
    if (eos || page + 27 > buf.length || buf.readUInt32BE(page) !== 0x4f676753 || buf[page + 4] !== 0) {
      throw new Error('Invalid or truncated Ogg page');
    }
    const flags = buf[page + 5];
    const segments = buf[page + 26];
    const body = page + 27 + segments;
    if (!page) serial = buf.readUInt32LE(page + 14);
    if (body > buf.length || (flags & ~7) || !!(flags & 2) !== (page === 0) ||
        !!(flags & 1) !== continued || buf.readUInt32LE(page + 14) !== serial ||
        buf.readUInt32LE(page + 18) !== sequence++) {
      throw new Error('Invalid Ogg page sequence or stream');
    }
    let end = body;
    for (let seg = page + 27; seg < body; seg++) {
      const size = buf[seg];
      if (!continued && packets < 3) {
        if (size < 7 || buf[end] !== 1 + 2 * packets || buf.toString('latin1', end + 1, end + 7) !== 'vorbis') {
          throw new Error('Missing Vorbis header packet');
        }
        if (packets === 0) {
          if (size !== 30 || buf.readUInt32LE(end + 7) !== 0 || !(buf[end + 29] & 1)) {
            throw new Error('Invalid Vorbis identification header');
          }
          channels = buf[end + 11];
          sampleRate = buf.readUInt32LE(end + 12);
        }
      }
      end += size;
      continued = size === 255;
      if (!continued) packets++;
    }
    if (end > buf.length) throw new Error('Truncated Ogg packet');
    let crc = 0;
    for (let i = page; i < end; i++) {
      const byte = i >= page + 22 && i < page + 26 ? 0 : buf[i];
      crc = (crc << 8) ^ oggCrc[(crc >>> 24) ^ byte];
    }
    if ((crc >>> 0) !== buf.readUInt32LE(page + 22)) throw new Error('Ogg CRC mismatch');
    eos = !!(flags & 4);
    if (eos) samples = Number(buf.readBigInt64LE(page + 6));
    page = end;
  }
  if (!eos || continued || packets < 4 || !Number.isSafeInteger(samples) || samples <= 0 || !sampleRate) {
    throw new Error('Incomplete Vorbis stream');
  }
  return { codec: 'vorbis', sampleRate, channels, duration: samples / sampleRate };
}

function main() {
  const opts = parseArgs(process.argv.slice(2));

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
      meta = probe(buf);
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
