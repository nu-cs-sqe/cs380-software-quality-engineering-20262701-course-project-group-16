import assert from 'node:assert/strict';
import test from 'node:test';
import { EventEmitter } from 'node:events';
import { PassThrough } from 'node:stream';
import { spawn } from 'node:child_process';
import { Engine } from '../electron/engine.cjs';

const fake = `
const lines = require('node:readline').createInterface({input: process.stdin});
lines.on('line', line => {
  const {op, name} = JSON.parse(line);
  if (op === 'exit') process.exit(1);
  else if (op === 'garble') console.log('oops');
  else if (op === 'reject') console.log(JSON.stringify({ok:false,error:'Invalid action'}));
  else console.log(JSON.stringify({ok:true,data:name}));
});`;
function engine() {
  return new Engine(spawn(process.execPath, ['-e', fake], {stdio:['pipe','pipe','ignore']}));
}
test('integration | answers stay paired with their requests, including after a rejected action', async () => {
  const port = engine();
  try {
    const results = await Promise.allSettled([
      port.request({op:'echo',name:'first'}), port.request({op:'reject'}),
      port.request({op:'echo',name:'third'})
    ]);
    assert.equal(results[0].value,'first');
    assert.match(results[1].reason.message,/Invalid action/);
    assert.equal(results[2].value,'third');
  } finally { await port.close(); }
});
test('integration | closing the window drains already submitted work', async () => {
  const port = engine();
  const active = port.request({op:'echo',name:'saved'});
  const closing = port.close();
  await assert.rejects(port.request({op:'echo'}));
  assert.equal(await active,'saved');
  await closing;
});
test('unit | an authentication failure carries its code independently of its wording', async () => {
  const child = new EventEmitter();
  child.stdin = new PassThrough();
  child.stdout = new PassThrough();
  const port = new Engine(child);
  try {
    const expired = port.request({ op: 'expired' });
    port.receive(JSON.stringify({ ok: false, error: 'Your session ended.', code: 'AUTH_REQUIRED' }));
    await assert.rejects(expired, { code: 'AUTH_REQUIRED' });

    const declined = port.request({ op: 'reject' });
    port.receive(JSON.stringify({ ok: false, error: 'Invalid action' }));
    await assert.rejects(declined, { code: undefined });
  } finally {
    child.stdout.end();
    child.stdin.end();
    child.emit('close');
  }
});
for (const op of ['exit','garble']) {
  test('integration | a broken engine rejects pending and future requests: '+op, async () => {
    const port = engine();
    const results = await Promise.allSettled([port.request({op}),port.request({op:'echo'})]);
    assert.ok(results.every(result=>result.status==='rejected'));
    await assert.rejects(port.request({op:'echo'}));
    await port.close();
  });
}

test('integration | closing after an unreadable reply preserves the first engine error', async () => {
  const port = engine();
  try {
    const unreadable = { message: 'The game engine returned an unreadable response.' };
    await assert.rejects(port.request({ op: 'garble' }), unreadable);
    await port.closed;
    await assert.rejects(port.request({ op: 'echo' }), unreadable);
  } finally {
    await port.close();
  }
});
