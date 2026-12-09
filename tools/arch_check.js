#!/usr/bin/env node
/**
 * 架构解耦与专用服务端客户端隔离门禁：
 * 1) 任意 sport/<A>/** 严禁导入 sport/<B>/**（A != B）；
 * 2) compat/maid/<A>/**（非 core/mixin/client）严禁导入 compat/maid/<B>/**（B != core/mixin/client && B != A）与 sport/<C>/**（C != A）；
 * 3) compat/maid/core/** 严禁导入任何 sport.* 或具体运动 compat/maid/<sport>.*；
 * 4) 统计并锁住 common/.../core/** -> sport/** 的 Phase 1 基线白名单（禁止任何新增跨包耦合，目标 Phase 2 清零）；
 * 5) 专用服务端客户端隔离门禁：
 *    a) 任意非客户端 Java 文件严禁引用 net.minecraft.client.*（仅豁免 MC 1.20.1 Yarn 公共映射 TooltipContext）
 *       以及加载器/渲染/第三方 Mod 客户端包（net.neoforged.neoforge.client.*、net.minecraftforge.client.*、
 *       net.fabricmc.fabric.api.client.*、touhoulittlemaid.client.*、simplebedrockmodel.client.*、blaze3d、lwjgl）；
 *    b) 任意非客户端 Java 文件严禁引用内部 io.github.hiroaaaa.ballsports...client... 包/类、
 *       BallSportsServices.client() 或已知客户端专属入口/渲染/界面类；
 *       （唯一例外：Forge 1.20.1 无 @Mod(dist=...)，客户端入口只能经由
 *        DistExecutor.*WhenOn(Dist.CLIENT, ...) 的 dist 守卫调用；该守卫先判 dist 再执行
 *        lambda，服务端不会解析 lambda 体，故放行该形态下的客户端入口类名引用。
 *        net.minecraft.client.* 与内部 *.client.* 包引用不适用此例外。）
 *    c) 所有 *mixins*.json 中位于公共 "mixins" 数组内的 Mixin 严禁处于 client 子包或引用客户端类（必须归入 "client" 数组）。
 *
 * 用法：node tools/arch_check.js [--quiet]
 */

const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '..');
const QUIET = process.argv.includes('--quiet');

const MODULE_ROOTS = ['common', 'compat-maid', 'forge', 'neoforge', 'fabric'];

// Phase 1 基线白名单：已有 core/** 引用 sport/** 的文件（Phase 2 目标清零，期间严禁新增文件）
const CORE_TO_SPORT_ALLOWLIST = new Set([
  'core/client/BallSportsAnimations.java',
  'core/client/BallSportsClient.java',
  'core/client/BallSportsClientState.java',
  'core/client/BallSportsGuidebookScreen.java',
  'core/client/BallSportsHud.java',
  'core/client/ModClientNetworking.java',
  'core/client/ScoreboardBlockEntityRenderer.java',
  'core/match/ScoreboardBlockEntity.java',
  'core/match/ScoreboardMatchRegistry.java',
  'core/net/ModNetworking.java',
  'core/registry/ModBlocks.java',
  'core/registry/ModEntities.java',
  'core/registry/ModItemGroups.java',
  'core/registry/ModItems.java',
  'core/server/BallSportsCommands.java',
  'core/util/StrokeType.java',
]);

// 允许存放客户端代码的显式平台/加载器客户端入口文件（位于包根而非 client/ 子包）
const ALLOWED_CLIENT_ENTRYPOINTS = new Set([
  'BallSportsNeoForgeClient.java',
  'BallSportsForgeClient.java',
  'BallSportsFabricClient.java',
  'ClientPlatformHelper.java',
  'NeoForgeClientPlatformHelper.java',
  'ForgeClientPlatformHelper.java',
  'FabricClientPlatformHelper.java',
]);

// MC 1.20.1 Yarn 中位于 net.minecraft.client.item 包下、但 Mojmap 实际映射到公共类 TooltipFlag 的最小白名单
const YARN_COMMON_CLIENT_PKG_ALLOWLIST = new Set([
  'net.minecraft.client.item.TooltipContext',
]);

const EXTERNAL_CLIENT_PKG_PATTERNS = [
  { label: 'net.neoforged.neoforge.client', re: /\b(net\.neoforged\.neoforge\.client\.[a-zA-Z0-9_.$]+)/ },
  { label: 'net.minecraftforge.client', re: /\b(net\.minecraftforge\.client\.[a-zA-Z0-9_.$]+)/ },
  { label: 'net.fabricmc.fabric.api.client', re: /\b(net\.fabricmc\.fabric\.api\.client\.[a-zA-Z0-9_.$]+)/ },
  { label: 'touhoulittlemaid.client', re: /\b(com\.github\.tartaricacid\.touhoulittlemaid\.client\.[a-zA-Z0-9_.$]+)/ },
  { label: 'simplebedrockmodel.client', re: /\b(com\.github\.tartaricacid\.simplebedrockmodel\.client\.[a-zA-Z0-9_.$]+)/ },
  { label: 'com.mojang.blaze3d', re: /\b(com\.mojang\.blaze3d\.[a-zA-Z0-9_.$]+)/ },
  { label: 'org.lwjgl', re: /\b(org\.lwjgl\.[a-zA-Z0-9_.$]+)/ },
];

const INTERNAL_CLIENT_PKG_RE = /\b(io\.github\.hiroaaaa\.ballsports(?:\.[a-zA-Z0-9_]+)*\.client(?:\.[a-zA-Z0-9_.$]+)?)/;
const CLIENT_SERVICE_CALL_RE = /\b(BallSportsServices\.client)\s*\(/;
const CLIENT_ONLY_CLASS_NAME_RE = /\b(BallSportsNeoForgeClient|BallSportsForgeClient|BallSportsFabricClient|NeoForgeClientPlatformHelper|ForgeClientPlatformHelper|FabricClientPlatformHelper|MaidPingPongConfigGui|MaidBoneAnimHelper|NeoForgeBilliardsTableRenderer|NeoForgeMahjongTableRenderer)\b/;
// Forge 1.20.1 的 dist 守卫（先判 dist，再执行 lambda，服务端不解析 lambda 体）
const DIST_GUARDED_CLIENT_RE = /\bDistExecutor\s*\.\s*(?:unsafe|safe)?(?:Run|Call)(?:WhenOn|ForDist)\s*\(\s*Dist\s*\.\s*CLIENT\b/;

function walkFiles(dir, predicate, out = []) {
  if (!fs.existsSync(dir)) return out;
  for (const ent of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, ent.name);
    if (ent.isDirectory()) {
      walkFiles(full, predicate, out);
    } else if (ent.isFile() && predicate(ent.name, full)) {
      out.push(full);
    }
  }
  return out;
}

function walkJavaFiles(dir, out = []) {
  return walkFiles(dir, (name) => name.endsWith('.java'), out);
}

function stripCommentsAndStrings(code) {
  // 词法级剥离注释与字符串/字符字面量，并严格保留换行符以确保报错行号精确
  let out = '';
  let i = 0;
  const n = code.length;
  while (i < n) {
    const ch = code[i];
    const next = i + 1 < n ? code[i + 1] : '';
    if (ch === '/' && next === '/') {
      while (i < n && code[i] !== '\n') i++;
      continue;
    }
    if (ch === '/' && next === '*') {
      i += 2;
      while (i < n) {
        if (code[i] === '*' && i + 1 < n && code[i + 1] === '/') {
          i += 2;
          break;
        }
        if (code[i] === '\n') out += '\n';
        i++;
      }
      continue;
    }
    if (ch === '"' || ch === "'") {
      const quote = ch;
      out += ' ';
      i++;
      while (i < n) {
        if (code[i] === '\\' && i + 1 < n) {
          if (code[i + 1] === '\n') out += '\n';
          i += 2;
          continue;
        }
        if (code[i] === quote) {
          i++;
          break;
        }
        if (code[i] === '\n') out += '\n';
        i++;
      }
      continue;
    }
    out += ch;
    i++;
  }
  return out;
}

function findMatches(cleanCode, regex) {
  const hits = [];
  const lines = cleanCode.split(/\r?\n/);
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    let m;
    const re = new RegExp(regex.source, 'g');
    while ((m = re.exec(line)) !== null) {
      hits.push({ line: i + 1, match: m[1] || m[0], snippet: line.trim() });
    }
  }
  return hits;
}

function findClientIsolationLeaks(cleanCode) {
  const leaks = [];
  for (const hit of findMatches(cleanCode, /\b(net\.minecraft\.client\.[a-zA-Z0-9_.$]+)/)) {
    if (!YARN_COMMON_CLIENT_PKG_ALLOWLIST.has(hit.match)) {
      leaks.push({ line: hit.line, kind: 'net.minecraft.client', symbol: hit.match, snippet: hit.snippet });
    }
  }
  for (const spec of EXTERNAL_CLIENT_PKG_PATTERNS) {
    for (const hit of findMatches(cleanCode, spec.re)) {
      leaks.push({ line: hit.line, kind: spec.label, symbol: hit.match, snippet: hit.snippet });
    }
  }
  for (const hit of findMatches(cleanCode, INTERNAL_CLIENT_PKG_RE)) {
    leaks.push({ line: hit.line, kind: 'internal *.client.*', symbol: hit.match, snippet: hit.snippet });
  }
  for (const hit of findMatches(cleanCode, CLIENT_SERVICE_CALL_RE)) {
    leaks.push({ line: hit.line, kind: 'BallSportsServices.client()', symbol: hit.match, snippet: hit.snippet });
  }
  for (const hit of findMatches(cleanCode, CLIENT_ONLY_CLASS_NAME_RE)) {
    // 仅豁免由 DistExecutor 的 Dist.CLIENT 守卫包住的客户端入口类名
    if (DIST_GUARDED_CLIENT_RE.test(hit.snippet)) {
      continue;
    }
    leaks.push({ line: hit.line, kind: 'client-only class', symbol: hit.match, snippet: hit.snippet });
  }
  return leaks;
}

function resolveMixinJavaFile(pkgName, entryName) {
  const relJava = path.join(...pkgName.split('.'), ...entryName.split('.')) + '.java';
  for (const mod of MODULE_ROOTS) {
    const candidate = path.join(ROOT, mod, 'src', 'main', 'java', relJava);
    if (fs.existsSync(candidate)) {
      return candidate;
    }
  }
  return null;
}

let violations = [];
let scannedFiles = 0;
let scannedMixinJsons = 0;
let auditedNonClientFiles = 0;
let coreToSportFiles = new Map();
let totalCoreToSportRefs = 0;

// 5c. 扫描所有 *mixins*.json：登记客户端 Mixin 白名单，并拦截误放入公共 "mixins" 数组的客户端 Mixin
const clientMixinFiles = new Set();
for (const mod of MODULE_ROOTS) {
  const resDir = path.join(ROOT, mod, 'src', 'main', 'resources');
  const mixinJsons = walkFiles(resDir, (name) => name.includes('mixin') && name.endsWith('.json'));
  for (const jsonPath of mixinJsons) {
    scannedMixinJsons++;
    const relJson = path.relative(ROOT, jsonPath).replace(/\\/g, '/');
    let parsed;
    try {
      parsed = JSON.parse(fs.readFileSync(jsonPath, 'utf8'));
    } catch (err) {
      violations.push(`${relJson}:1 [mixin-json invalid JSON] ${err.message}`);
      continue;
    }
    const pkgName = typeof parsed.package === 'string' ? parsed.package : '';
    const clientEntries = Array.isArray(parsed.client) ? parsed.client : [];
    const commonEntries = Array.isArray(parsed.mixins) ? parsed.mixins : [];

    for (const entry of clientEntries) {
      const resolved = resolveMixinJavaFile(pkgName, entry);
      if (resolved) {
        clientMixinFiles.add(path.relative(ROOT, resolved).replace(/\\/g, '/'));
      }
    }

    for (const entry of commonEntries) {
      const inClientSubpkg = /(^|\.)client(\.|$)/.test(entry) || /(^|\.)client(\.|$)/.test(pkgName);
      if (inClientSubpkg) {
        violations.push(`${relJson} [mixin-json: client-package mixin "${entry}" placed in common "mixins" array]`);
        continue;
      }
      const resolved = resolveMixinJavaFile(pkgName, entry);
      if (!resolved) continue;
      const clean = stripCommentsAndStrings(fs.readFileSync(resolved, 'utf8'));
      const leaks = findClientIsolationLeaks(clean);
      if (leaks.length > 0) {
        const first = leaks[0];
        violations.push(`${relJson} [mixin-json: mixin "${entry}" references client symbol ${first.symbol} (L${first.line}) but is in common "mixins" array]`);
      }
    }
  }
}

function isAllowedClientFile(relFromRoot, relFromPkg) {
  if (relFromPkg.startsWith('client/') || relFromPkg.includes('/client/')) {
    return true;
  }
  if (clientMixinFiles.has(relFromRoot)) {
    return true;
  }
  const baseName = path.basename(relFromPkg);
  return ALLOWED_CLIENT_ENTRYPOINTS.has(baseName);
}

for (const mod of MODULE_ROOTS) {
  const javaBase = path.join(ROOT, mod, 'src', 'main', 'java', 'io', 'github', 'hiroaaaa', 'ballsports');
  if (!fs.existsSync(javaBase)) continue;
  for (const file of walkJavaFiles(javaBase)) {
    scannedFiles++;
    const relFromPkg = path.relative(javaBase, file).replace(/\\/g, '/');
    const relFromRoot = path.relative(ROOT, file).replace(/\\/g, '/');
    const clean = stripCommentsAndStrings(fs.readFileSync(file, 'utf8'));

    // 5a & 5b. 专用服务端客户端类隔离检查（覆盖所有模块的非客户端源文件）
    if (!isAllowedClientFile(relFromRoot, relFromPkg)) {
      auditedNonClientFiles++;
      for (const leak of findClientIsolationLeaks(clean)) {
        violations.push(`${relFromRoot}:${leak.line} [dedicated-server: non-client -> ${leak.kind} (${leak.symbol})] ${leak.snippet}`);
      }
    }

    // 1. sport/<A>/** 不能引用 sport/<B>/**
    const sportMatch = /^sport\/([^/]+)\//.exec(relFromPkg);
    if (sportMatch) {
      const ownSport = sportMatch[1];
      for (const hit of findMatches(clean, /io\.github\.hiroaaaa\.ballsports\.sport\.([a-zA-Z0-9_]+)\b/)) {
        if (hit.match !== ownSport) {
          violations.push(`${relFromRoot}:${hit.line} [sport/${ownSport} -> sport/${hit.match}] ${hit.snippet}`);
        }
      }
      continue;
    }

    // 2 & 3. compat/maid/<slice>/**
    const maidSliceMatch = /^compat\/maid\/([^/]+)\//.exec(relFromPkg);
    if (maidSliceMatch) {
      const slice = maidSliceMatch[1];
      if (slice === 'mixin' || slice === 'client') continue;
      if (slice === 'core') {
        for (const hit of findMatches(clean, /io\.github\.hiroaaaa\.ballsports\.sport\.([a-zA-Z0-9_]+)\b/)) {
          violations.push(`${relFromRoot}:${hit.line} [compat/maid/core -> sport/${hit.match}] ${hit.snippet}`);
        }
        for (const hit of findMatches(clean, /io\.github\.hiroaaaa\.ballsports\.compat\.maid\.([a-zA-Z0-9_]+)\b/)) {
          if (hit.match !== 'core' && !/^[A-Z]/.test(hit.match)) {
            violations.push(`${relFromRoot}:${hit.line} [compat/maid/core -> compat/maid/${hit.match}] ${hit.snippet}`);
          }
        }
      } else {
        for (const hit of findMatches(clean, /io\.github\.hiroaaaa\.ballsports\.sport\.([a-zA-Z0-9_]+)\b/)) {
          if (hit.match !== slice) {
            violations.push(`${relFromRoot}:${hit.line} [compat/maid/${slice} -> sport/${hit.match}] ${hit.snippet}`);
          }
        }
        for (const hit of findMatches(clean, /io\.github\.hiroaaaa\.ballsports\.compat\.maid\.([a-zA-Z0-9_]+)\b/)) {
          if (hit.match !== slice && hit.match !== 'core' && hit.match !== 'mixin' && hit.match !== 'client' && !/^[A-Z]/.test(hit.match)) {
            violations.push(`${relFromRoot}:${hit.line} [compat/maid/${slice} -> compat/maid/${hit.match}] ${hit.snippet}`);
          }
        }
      }
      continue;
    }

    // 4. common core/** -> sport/** 基线审计与防新增
    if (mod === 'common' && relFromPkg.startsWith('core/')) {
      const hits = findMatches(clean, /io\.github\.hiroaaaa\.ballsports\.sport\.([a-zA-Z0-9_]+)\b/);
      if (hits.length > 0) {
        totalCoreToSportRefs += hits.length;
        coreToSportFiles.set(relFromPkg, hits.length);
        if (!CORE_TO_SPORT_ALLOWLIST.has(relFromPkg)) {
          violations.push(`${relFromRoot}:${hits[0].line} [NEW core -> sport/${hits[0].match} not in Phase-1 allowlist] ${hits[0].snippet}`);
        }
      }
    }
  }
}

if (!QUIET) {
  process.stdout.write(`=== 架构隔离与专用服务端门禁（arch_check）：扫描 ${scannedFiles} 个源文件 / ${auditedNonClientFiles} 个非客户端文件 / ${scannedMixinJsons} 个 Mixin 配置 ===\n`);
  process.stdout.write(`ℹ️ Phase 1 基线白名单：core/** -> sport/** 共 ${coreToSportFiles.size} 个文件 / ${totalCoreToSportRefs} 处引用（目标 Phase 2 清零）\n`);
}

if (violations.length > 0) {
  process.stderr.write(`\n❌ 发现 ${violations.length} 处架构/专用服务端隔离越界：\n\n`);
  for (const v of violations) {
    process.stderr.write(`  - ${v}\n`);
  }
  process.stderr.write('\n');
  process.exit(1);
}

if (!QUIET) {
  process.stdout.write('✅ 跨运动隔离、女仆联动隔离、专用服务端客户端隔离与 Mixin 分端检查 100% 通过。\n');
}
