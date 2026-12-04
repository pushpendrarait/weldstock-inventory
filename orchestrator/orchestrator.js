#!/usr/bin/env node

/**
 * WeldStock Inventory - Hierarchical Multi-Agent Orchestrator CLI (Apex Pattern)
 * Hierarchy:
 *   weldstock-pm -> [weldstock-ba, weldstock-tech-lead -> [weldstock-db, weldstock-java, weldstock-android, weldstock-ios, weldstock-deploy-qa]]
 */

import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = path.resolve(__dirname, '..');

const agentsConfigPath = path.join(ROOT_DIR, 'agents', 'agents.config.json');
const agentsConfig = JSON.parse(fs.readFileSync(agentsConfigPath, 'utf-8'));

const BANNER = `
========================================================================
⚡ WELDSTOCK INVENTORY: WELDING ELECTRODE INVENTORY PLATFORM
   Hierarchical Multi-Agent Orchestrator (Apex Pattern)
   Android Compose + iOS SwiftUI + Java 21 Render API + Neon PostgreSQL
========================================================================
`;

function log(msg, color = '\x1b[0m') {
  console.log(`${color}${msg}\x1b[0m`);
}

function renderOrgNode(slug, prefix = '', isLast = true, isRoot = false) {
  const agent = agentsConfig.agents[slug];
  if (!agent) return;
  const connector = isRoot ? '  ' : `${prefix}${isLast ? '└── ' : '├── '}`;
  const reportsLabel = agent.reportsTo === null ? 'root' : `reportsTo: ${agent.reportsTo}`;
  const nodeColor = isRoot ? '\x1b[36m' : agent.directReports?.length ? '\x1b[33m' : '\x1b[32m';
  log(`${connector}[${agent.slug}] ${agent.name} — ${agent.role} (${reportsLabel})`, nodeColor);

  const children = agent.directReports || [];
  const childPrefix = isRoot ? '  ' : `${prefix}${isLast ? '    ' : '│   '}`;
  children.forEach((childSlug, index) => {
    renderOrgNode(childSlug, childPrefix, index === children.length - 1, false);
  });
}

function printStatus() {
  console.log(BANNER);
  const agentCount = Object.keys(agentsConfig.agents).length;
  log(`🌳 HIERARCHICAL MULTI-AGENT ORG TREE (${agentCount} AGENTS / 3 CLOUD TIERS):`, '\x1b[36m');
  Object.values(agentsConfig.agents)
    .filter(a => a.reportsTo === null)
    .forEach((root, idx, arr) => renderOrgNode(root.slug, '  ', idx === arr.length - 1, true));

  const kanbanPath = path.join(ROOT_DIR, 'kanban.json');
  if (fs.existsSync(kanbanPath)) {
    const kanban = JSON.parse(fs.readFileSync(kanbanPath, 'utf-8'));
    log('\n📋 WORK PACKAGE LANES (kanban.json):', '\x1b[35m');
    for (const lane of ['done', 'review', 'doing', 'backlog']) {
      const items = kanban.lanes?.[lane] || [];
      items.forEach(item => {
        log(`  [${lane.toUpperCase().padEnd(7)}] ${item.id.padEnd(6)} (${item.agent.padEnd(19)}) ${item.title}`);
      });
    }
  }
  console.log('');
}

function verifyConstraints() {
  console.log(BANNER);
  log('🔍 RUNNING WELDSTOCK ARCHITECTURAL & DELIVERABLE AUDITS...', '\x1b[36m');
  let passed = 0;
  const checks = [
    {
      name: 'BA Requirements (docs/brd.md, docs/prd.md, spec.md)',
      ok: () =>
        fs.existsSync(path.join(ROOT_DIR, 'docs', 'brd.md')) &&
        fs.existsSync(path.join(ROOT_DIR, 'docs', 'prd.md')) &&
        fs.existsSync(path.join(ROOT_DIR, 'spec.md'))
    },
    {
      name: 'Neon PostgreSQL Schema & Data Model (schema.sql + data-model.md)',
      ok: () => {
        const p = path.join(ROOT_DIR, 'backend', 'src', 'main', 'resources', 'db', 'schema.sql');
        return fs.existsSync(p) &&
          fs.existsSync(path.join(ROOT_DIR, 'data-model.md')) &&
          fs.readFileSync(p, 'utf-8').includes('inventory_transactions');
      }
    },
    {
      name: 'Java 21 Spring Boot Middleware + NeonDataSourceConfig + Dockerfile',
      ok: () =>
        fs.existsSync(path.join(ROOT_DIR, 'backend', 'pom.xml')) &&
        fs.existsSync(path.join(ROOT_DIR, 'backend', 'Dockerfile')) &&
        fs.existsSync(path.join(ROOT_DIR, 'backend', 'src', 'main', 'java', 'com', 'weldstock', 'config', 'NeonDataSourceConfig.java'))
    },
    {
      name: 'Render Blueprint (render.yaml)',
      ok: () => {
        const p = path.join(ROOT_DIR, 'render.yaml');
        return fs.existsSync(p) && fs.readFileSync(p, 'utf-8').includes('DATABASE_URL');
      }
    },
    {
      name: 'Native Jetpack Compose Android Client (android/)',
      ok: () =>
        fs.existsSync(path.join(ROOT_DIR, 'android', 'app', 'build.gradle.kts')) &&
        fs.existsSync(path.join(ROOT_DIR, 'android', 'app', 'src', 'main', 'kotlin', 'com', 'weldstock', 'inventory', 'MainActivity.kt')) &&
        fs.existsSync(path.join(ROOT_DIR, 'android', 'app', 'src', 'main', 'kotlin', 'com', 'weldstock', 'inventory', 'network', 'WeldApiClient.kt'))
    },
    {
      name: 'Native SwiftUI iOS Client & macOS CI (ios/ + ios-build.yml)',
      ok: () =>
        fs.existsSync(path.join(ROOT_DIR, 'ios', 'project.yml')) &&
        fs.existsSync(path.join(ROOT_DIR, 'ios', 'WeldStockApp', 'WeldStockApp.swift')) &&
        fs.existsSync(path.join(ROOT_DIR, 'ios', 'WeldStockApp', 'Network', 'WeldApiClient.swift')) &&
        fs.existsSync(path.join(ROOT_DIR, '.github', 'workflows', 'ios-build.yml'))
    },
    {
      name: 'Firebase Hosting APK Download Portal (firebase.json + hosting/index.html)',
      ok: () =>
        fs.existsSync(path.join(ROOT_DIR, 'firebase.json')) &&
        fs.existsSync(path.join(ROOT_DIR, 'hosting', 'index.html'))
    },
    {
      name: 'PM Governance & QA Evidence (docs/pm-status-report.md + docs/qa/)',
      ok: () =>
        fs.existsSync(path.join(ROOT_DIR, 'docs', 'pm-status-report.md')) &&
        fs.existsSync(path.join(ROOT_DIR, 'docs', 'qa', 'test-plan-and-cases.md')) &&
        fs.existsSync(path.join(ROOT_DIR, 'docs', 'qa', 'test-evidence-and-release-certification.md'))
    }
  ];

  checks.forEach((c, idx) => {
    const ok = c.ok();
    if (ok) passed++;
    log(`  [${ok ? 'PASS' : 'FAIL'} ${idx + 1}/${checks.length}] ${c.name}`, ok ? '\x1b[32m' : '\x1b[31m');
  });

  log(`\nAUDIT RESULT: ${passed}/${checks.length} checks passed.`, passed === checks.length ? '\x1b[32m' : '\x1b[31m');
  return passed === checks.length;
}

function runAgent(agentSlug) {
  const agent = agentsConfig.agents[agentSlug];
  if (!agent) {
    log(`Unknown agent: ${agentSlug}`, '\x1b[31m');
    return false;
  }
  log(`\n🚀 AGENT [${agent.slug}] — ${agent.name} (${agent.role})`, '\x1b[36m');
  log(`Reports To: ${agent.reportsTo || 'ROOT COORDINATOR'}`);
  let ok = true;
  for (const art of agent.artifacts) {
    const exists = fs.existsSync(path.join(ROOT_DIR, art));
    log(`  ${exists ? '✓' : '✗'} ${art}`, exists ? '\x1b[32m' : '\x1b[31m');
    if (!exists) ok = false;
  }
  return ok;
}

function runPipeline() {
  printStatus();
  let allOk = true;
  for (const slug of Object.keys(agentsConfig.agents)) {
    if (!runAgent(slug)) allOk = false;
  }
  if (!verifyConstraints()) allOk = false;
  return allOk;
}

const cmd = process.argv[2] || 'status';
switch (cmd) {
  case 'status':
    printStatus();
    break;
  case 'verify':
    if (!verifyConstraints()) process.exit(1);
    break;
  case 'run-agent':
    if (!runAgent(process.argv[3])) process.exit(1);
    break;
  case 'pipeline':
    if (!runPipeline()) process.exit(1);
    break;
  default:
    log(`Unknown command: ${cmd}. Use status | verify | run-agent | pipeline`, '\x1b[31m');
    process.exit(1);
}
