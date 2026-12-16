package com.example.util

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates a complete, zero-dependency, ready-to-deploy Vercel Live DNS-over-HTTPS (DoH)
 * Server project pre-populated with the user's current custom DNS records & blocklist.
 *
 * Deployed URL works directly in:
 * - Chrome / Brave / Firefox / Edge Secure DNS (`https://<app>.vercel.app/dns-query`)
 * - Android DoH clients (Intra / Nebulo / RethinkDNS)
 * - Termux & curl (`GET /dns-query?name=example.com&type=A` or RFC 8484 binary)
 */
object VercelDnsProjectGenerator {

    data class VercelProjectBundle(
        val filename: String,
        val files: Map<String, String>,
        val zipBytes: ByteArray
    )

    fun generateProjectFiles(
        customRecords: List<LocalDnsServerManager.CustomDnsRecord> = LocalDnsServerManager.listRecords(),
        blockedDomains: List<String> = LocalDnsServerManager.listBlockedDomains(),
        upstreamHost: String = LocalDnsServerManager.getUpstream()
    ): Map<String, String> {
        val upstreamDoh = when (upstreamHost.trim()) {
            "8.8.8.8", "8.8.4.4" -> "https://dns.google/dns-query"
            "9.9.9.9" -> "https://dns.quad9.net/dns-query"
            else -> "https://cloudflare-dns.com/dns-query"
        }

        val recordsJson = customRecords.joinToString(",\n") { rec ->
            """    { "host": ${jStr(rec.host)}, "type": ${jStr(rec.type)}, "value": ${jStr(rec.value)}, "ttl": ${rec.ttl} }"""
        }
        val blockedJson = blockedDomains.joinToString(", ") { jStr(it) }

        val dnsConfigJson = """
{
  "upstreamDoh": "$upstreamDoh",
  "customRecords": [
$recordsJson
  ],
  "blockedDomains": [$blockedJson]
}
""".trimIndent() + "\n"

        val packageJson = """
{
  "name": "my-vercel-live-dns",
  "version": "1.0.0",
  "private": true,
  "description": "Custom Live DNS-over-HTTPS (RFC 8484 + JSON) Server for Vercel",
  "engines": {
    "node": ">=18.0.0"
  }
}
""".trimIndent() + "\n"

        val vercelJson = """
{
  "version": 2,
  "rewrites": [
    { "source": "/dns-query", "destination": "/api/dns-query" },
    { "source": "/resolve", "destination": "/api/dns-query" },
    { "source": "/", "destination": "/api/index" }
  ],
  "headers": [
    {
      "source": "/(.*)",
      "headers": [
        { "key": "Access-Control-Allow-Origin", "value": "*" },
        { "key": "Access-Control-Allow-Methods", "value": "GET, POST, OPTIONS" },
        { "key": "Access-Control-Allow-Headers", "value": "Content-Type, Accept" }
      ]
    }
  ]
}
""".trimIndent() + "\n"

        val apiDnsQueryJs = """
const fs = require('fs');
const path = require('path');

const configPath = path.join(process.cwd(), 'dns-config.json');
const config = JSON.parse(fs.readFileSync(configPath, 'utf8'));

const TYPE_MAP = { A: 1, NS: 2, CNAME: 5, PTR: 12, MX: 15, TXT: 16, AAAA: 28, ANY: 255 };
const CODE_TO_TYPE = Object.fromEntries(Object.entries(TYPE_MAP).map(([k, v]) => [v, k]));

function isBlocked(domain) {
  const d = domain.toLowerCase().replace(/\.$/, '');
  return (config.blockedDomains || []).some((b) => {
    const clean = b.toLowerCase().replace(/^\*\./, '').replace(/\.$/, '');
    return d === clean || d.endsWith('.' + clean);
  });
}

function findCustomRecord(domain, qType) {
  const d = domain.toLowerCase().replace(/\.$/, '');
  const tName = CODE_TO_TYPE[qType] || 'A';
  const list = config.customRecords || [];
  let match = list.find((r) => r.host.toLowerCase() === d && r.type.toUpperCase() === tName);
  if (match) return match;
  if (qType === 1 || qType === 28) {
    match = list.find((r) => r.host.toLowerCase() === d && r.type.toUpperCase() === 'CNAME');
    if (match) return match;
  }
  const dot = d.indexOf('.');
  if (dot > 0) {
    const wc = '*' + d.slice(dot);
    match = list.find((r) => r.host.toLowerCase() === wc && r.type.toUpperCase() === tName);
    if (match) return match;
  }
  return null;
}

function parseQuestion(buf) {
  if (!buf || buf.length < 13) return null;
  const txId = buf.readUInt16BE(0);
  const flags = buf.readUInt16BE(2);
  let off = 12;
  const labels = [];
  while (off < buf.length) {
    const len = buf[off];
    if (len === 0) { off++; break; }
    if ((len & 0xc0) === 0xc0 || off + 1 + len > buf.length) return null;
    labels.push(buf.toString('ascii', off + 1, off + 1 + len));
    off += 1 + len;
  }
  if (off + 4 > buf.length) return null;
  const qType = buf.readUInt16BE(off);
  const qClass = buf.readUInt16BE(off + 2);
  return { txId, flags, domain: labels.join('.').toLowerCase(), qType, qClass, end: off + 4 };
}

function encodeDomainName(domain) {
  const parts = domain.replace(/\.$/, '').split('.').filter(Boolean);
  const chunks = [];
  for (const p of parts) {
    const b = Buffer.from(p, 'ascii');
    chunks.push(Buffer.from([b.length]), b);
  }
  chunks.push(Buffer.from([0]));
  return Buffer.concat(chunks);
}

function encodeRdata(type, value) {
  const t = type.toUpperCase();
  if (t === 'A') {
    const octets = value.split('.').map((n) => Number(n) & 0xff);
    return octets.length === 4 ? Buffer.from(octets) : null;
  }
  if (t === 'AAAA') {
    if (value === '::') return Buffer.alloc(16);
    const halves = value.split('::');
    const left = halves[0] ? halves[0].split(':').map((h) => parseInt(h, 16)) : [];
    const right = halves[1] ? halves[1].split(':').map((h) => parseInt(h, 16)) : [];
    const missing = Math.max(0, 8 - left.length - right.length);
    const groups = [...left, ...Array(missing).fill(0), ...right];
    if (groups.length !== 8) return null;
    const b = Buffer.alloc(16);
    groups.forEach((g, i) => b.writeUInt16BE(g & 0xffff, i * 2));
    return b;
  }
  if (t === 'TXT') {
    const raw = Buffer.from(value, 'utf8').subarray(0, 255);
    return Buffer.concat([Buffer.from([raw.length]), raw]);
  }
  if (t === 'CNAME') return encodeDomainName(value);
  return null;
}

function buildWireResponse(queryBuf, q, type, value, ttl = 300) {
  const rdata = encodeRdata(type, value);
  if (!rdata) return null;
  const ansType = TYPE_MAP[type.toUpperCase()] || 1;
  const hdr = Buffer.alloc(12);
  hdr.writeUInt16BE(q.txId, 0);
  hdr.writeUInt16BE(0x8480 | (q.flags & 0x0100), 2);
  hdr.writeUInt16BE(1, 4); // QDCOUNT
  hdr.writeUInt16BE(1, 6); // ANCOUNT
  const qSec = queryBuf.subarray(12, q.end);
  const rr = Buffer.alloc(12);
  rr.writeUInt16BE(0xc00c, 0);
  rr.writeUInt16BE(ansType, 2);
  rr.writeUInt16BE(1, 4);
  rr.writeUInt32BE(ttl, 6);
  rr.writeUInt16BE(rdata.length, 10);
  return Buffer.concat([hdr, qSec, rr, rdata]);
}

async function readRawBody(req) {
  const chunks = [];
  for await (const chunk of req) chunks.push(chunk);
  return Buffer.concat(chunks);
}

module.exports = async (req, res) => {
  res.setHeader('Access-Control-Allow-Origin', '*');
  if (req.method === 'OPTIONS') return res.status(204).end();

  const upstream = config.upstreamDoh || 'https://cloudflare-dns.com/dns-query';

  // Mode 1: JSON DNS API (?name=example.com&type=A)
  if (req.query && req.query.name) {
    const name = String(req.query.name).trim().toLowerCase().replace(/\.$/, '');
    const typeName = String(req.query.type || 'A').trim().toUpperCase();
    const qType = TYPE_MAP[typeName] || Number(typeName) || 1;

    if (isBlocked(name)) {
      const ip = qType === 28 ? '::' : '0.0.0.0';
      return res.status(200).json({
        Status: 0, TC: false, RD: true, RA: true, Source: 'vercel-blocklist',
        Question: [{ name: name + '.', type: qType }],
        Answer: [{ name: name + '.', type: qType, TTL: 60, data: ip }]
      });
    }
    const custom = findCustomRecord(name, qType);
    if (custom) {
      return res.status(200).json({
        Status: 0, TC: false, RD: true, RA: true, Source: 'vercel-custom',
        Question: [{ name: name + '.', type: qType }],
        Answer: [{ name: name + '.', type: TYPE_MAP[custom.type.toUpperCase()] || 1, TTL: custom.ttl || 300, data: custom.value }]
      });
    }
    const upRes = await fetch(upstream + '?name=' + encodeURIComponent(name) + '&type=' + encodeURIComponent(typeName), {
      headers: { Accept: 'application/dns-json' }
    });
    const data = await upRes.text();
    res.setHeader('Content-Type', 'application/dns-json; charset=utf-8');
    return res.status(upRes.status).send(data);
  }

  // Mode 2: RFC 8484 Binary Wire DNS-over-HTTPS (GET ?dns=base64url or POST application/dns-message)
  let dnsBuf = null;
  if (req.method === 'POST') {
    dnsBuf = await readRawBody(req);
  } else if (req.query && req.query.dns) {
    const b64 = String(req.query.dns).replace(/-/g, '+').replace(/_/g, '/');
    dnsBuf = Buffer.from(b64, 'base64');
  }

  if (!dnsBuf || dnsBuf.length < 12) {
    return res.status(400).json({ error: 'Provide ?name=domain&type=A or RFC 8484 ?dns=<base64url> / POST application/dns-message' });
  }

  const q = parseQuestion(dnsBuf);
  if (q) {
    if (isBlocked(q.domain)) {
      const wire = buildWireResponse(dnsBuf, q, q.qType === 28 ? 'AAAA' : 'A', q.qType === 28 ? '::' : '0.0.0.0', 60);
      if (wire) {
        res.setHeader('Content-Type', 'application/dns-message');
        return res.status(200).send(wire);
      }
    }
    const custom = findCustomRecord(q.domain, q.qType);
    if (custom) {
      const wire = buildWireResponse(dnsBuf, q, custom.type, custom.value, custom.ttl || 300);
      if (wire) {
        res.setHeader('Content-Type', 'application/dns-message');
        return res.status(200).send(wire);
      }
    }
  }

  // Forward wire packet to upstream DoH
  const upRes = await fetch(upstream, {
    method: 'POST',
    headers: { 'Content-Type': 'application/dns-message', Accept: 'application/dns-message' },
    body: dnsBuf
  });
  const outBuf = Buffer.from(await upRes.arrayBuffer());
  res.setHeader('Content-Type', 'application/dns-message');
  return res.status(upRes.status).send(outBuf);
};
""".trimIndent() + "\n"

        val apiIndexJs = """
const fs = require('fs');
const path = require('path');

module.exports = (req, res) => {
  const cfg = JSON.parse(fs.readFileSync(path.join(process.cwd(), 'dns-config.json'), 'utf8'));
  const host = req.headers.host || 'your-app.vercel.app';
  const dohUrl = 'https://' + host + '/dns-query';

  if ((req.headers.accept || '').includes('application/json')) {
    return res.status(200).json({
      status: 'live',
      dohUrl,
      jsonApi: 'https://' + host + '/resolve?name=example.com&type=A',
      upstreamDoh: cfg.upstreamDoh,
      customRecords: cfg.customRecords,
      blockedDomains: cfg.blockedDomains
    });
  }

  res.setHeader('Content-Type', 'text/html; charset=utf-8');
  return res.status(200).send(`<!doctype html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Live Vercel DoH DNS Server</title>
<style>body{font-family:system-ui,monospace;background:#0f172a;color:#e2e8f0;max-width:720px;margin:2rem auto;padding:1rem}
code,pre{background:#020617;color:#34d399;padding:.4rem .6rem;border-radius:8px;display:block;overflow:auto}
.card{background:#1e293b;padding:1rem 1.2rem;border-radius:12px;margin:1rem 0}</style></head>
<body>
<h1>🌐 Live Vercel DNS-over-HTTPS (DoH) Server</h1>
<div class="card"><strong>Browser / Android DoH Endpoint (RFC 8484):</strong><code>${'$'}{dohUrl}</code></div>
<div class="card"><strong>JSON DNS Lookup Test:</strong><code>curl "${'$'}{dohUrl}?name=example.com&type=A"</code></div>
<div class="card"><strong>Upstream:</strong> ${'$'}{cfg.upstreamDoh}<br><strong>Custom Records:</strong> ${'$'}{(cfg.customRecords||[]).length} | <strong>Blocked Domains:</strong> ${'$'}{(cfg.blockedDomains||[]).length}</div>
</body></html>`);
};
""".trimIndent() + "\n"

        val readmeMd = """
# 🌐 My Live Vercel DNS-over-HTTPS (DoH) Server

Generated by **Termux Browser (`tbrowser`)**. Supports both **RFC 8484 binary DNS-over-HTTPS** (`application/dns-message`) and **JSON DNS API** (`/dns-query?name=example.com&type=A`).

## 🚀 Termux Se 3 Steps Me Vercel Par Live Deploy Karein

```bash
# 1. Vercel CLI install karein (agar installed nahi hai)
npm install -g vercel

# 2. Vercel login karein
vercel login

# 3. Live deploy karein!
vercel --prod
```

## 🔧 Custom Records & Blocklist Edit Karein
`dns-config.json` edit karke apne custom domains (`A`, `AAAA`, `TXT`, `CNAME`) ya ad/domain blocklist add karein aur dobara `vercel --prod` chalayein.

## 📱 Browser / Android Me Use Karein
- **Chrome / Brave / Firefox Secure DNS**: `https://<your-app>.vercel.app/dns-query`
- **Android DoH Apps (Intra / Nebulo / RethinkDNS)**: `https://<your-app>.vercel.app/dns-query`
- **Termux Test**: `curl "https://<your-app>.vercel.app/dns-query?name=tbrowser.local&type=A"`
""".trimIndent() + "\n"

        return linkedMapOf(
            "package.json" to packageJson,
            "vercel.json" to vercelJson,
            "dns-config.json" to dnsConfigJson,
            "api/dns-query.js" to apiDnsQueryJs,
            "api/index.js" to apiIndexJs,
            "README.md" to readmeMd
        )
    }

    fun generateZipBundle(
        customRecords: List<LocalDnsServerManager.CustomDnsRecord> = LocalDnsServerManager.listRecords(),
        blockedDomains: List<String> = LocalDnsServerManager.listBlockedDomains(),
        upstreamHost: String = LocalDnsServerManager.getUpstream()
    ): VercelProjectBundle {
        val files = generateProjectFiles(customRecords, blockedDomains, upstreamHost)
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            files.forEach { (path, content) ->
                zos.putNextEntry(ZipEntry("vercel-dns-server/$path"))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return VercelProjectBundle(
            filename = "vercel-dns-server.zip",
            files = files,
            zipBytes = baos.toByteArray()
        )
    }

    private fun jStr(v: String): String {
        val esc = v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
        return "\"$esc\""
    }
}
