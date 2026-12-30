// Fausse API Anthropic, locale : fait dérouler au VRAI Claude Code un scénario d'appels d'outils. Aucune clé, aucun réseau.
import http from 'node:http'
import fs from 'node:fs'
const port = +process.argv[2], plan = JSON.parse(fs.readFileSync(process.argv[3], 'utf8')), mode = process.argv[4] || 'normal'
const vus = []
http.createServer((q, r) => {
  let c = ''; q.on('data', d => c += d); q.on('end', () => {
    if (q.url === '/vus') return r.end(JSON.stringify(vus))
    if (!q.url.startsWith('/v1/messages') || q.method !== 'POST') { r.writeHead(q.method === 'HEAD' ? 200 : 404); return r.end('{}') }
    const o = JSON.parse(c); if (q.url.includes('count_tokens')) return r.end('{"input_tokens":10}')
    const n = o.messages.filter(m => m.role === 'assistant').length
    const der = o.messages.at(-1), res = Array.isArray(der.content) ? der.content.filter(b => b.type === 'tool_result').map(b => JSON.stringify(b.content).slice(0, 300)) : []
    vus.push({ outils: (o.tools || []).map(t => t.name), systeme: JSON.stringify(o.system || '').length, modele: o.model, resultats: res })
    if (mode === 'limite') { r.writeHead(429, { 'content-type': 'application/json', 'anthropic-ratelimit-unified-status': 'rejected', 'anthropic-ratelimit-unified-reset': String(Math.floor(Date.now() / 1000) + 7200), 'anthropic-ratelimit-unified-representative-claim': 'five_hour', 'x-should-retry': 'false' }); return r.end('{"type":"error","error":{"type":"rate_limit_error","message":"limite"}}') }
    const e = plan[n]; const blocs = [{ type: 'text', text: e?.texte || 'Voilà, terminé.' }]; if (e?.outil) blocs.push({ type: 'tool_use', id: 'toolu_' + n, name: e.outil, input: e.args || {} })
    r.writeHead(200, { 'content-type': 'text/event-stream' }); const ev = (t, d) => r.write(`event: ${t}\ndata: ${JSON.stringify({ type: t, ...d })}\n\n`)
    ev('message_start', { message: { id: 'msg_' + n, type: 'message', role: 'assistant', model: o.model, content: [], stop_reason: null, stop_sequence: null, usage: { input_tokens: 10, output_tokens: 1 } } })
    blocs.forEach((b, i) => { if (b.type === 'text') { ev('content_block_start', { index: i, content_block: { type: 'text', text: '' } }); ev('content_block_delta', { index: i, delta: { type: 'text_delta', text: b.text } }) } else { ev('content_block_start', { index: i, content_block: { ...b, input: {} } }); ev('content_block_delta', { index: i, delta: { type: 'input_json_delta', partial_json: JSON.stringify(b.input) } }) } ev('content_block_stop', { index: i }) })
    ev('message_delta', { delta: { stop_reason: e?.outil ? 'tool_use' : 'end_turn', stop_sequence: null }, usage: { output_tokens: 9 } }); ev('message_stop', {}); r.end()
  })
}).listen(port, '127.0.0.1')
