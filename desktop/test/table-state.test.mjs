import test from 'node:test';
import assert from 'node:assert/strict';
import {
  acceptsSnapshot, handoffGate, validTarget, publicSnapshot, chipText, seatedNames, seatLabel, wagerScale,
} from '../src/table-state.mjs';

const turn = { engineId: 'engine-a', handId: 'hand-7', revision: 2, actor: 3 };
const hole = [{ rank: 'ACE', suit: 'HEARTS' }, { rank: 'KING', suit: 'SPADES' }];

test('unit | seat badges describe the accepted action or current table state', () => {
  for (const action of ['BET', 'RAISE', 'CALL', 'CHECK', 'FORCED_POST']) {
    assert.equal(seatLabel('ACTIVE', action, false, false), action);
  }
  assert.equal(seatLabel('FOLDED', 'FOLD', false, false), 'FOLD');
  assert.equal(seatLabel('ALL_IN', 'CALL', false, false), 'ALL_IN');
  assert.equal(seatLabel('ACTIVE', 'CALL', true, false), 'acting');
  assert.equal(seatLabel('ACTIVE', 'BET', false, true), 'winner');
  assert.equal(seatLabel('DEPARTED', 'FOLD', false, false), 'DEPARTED');
  assert.equal(seatLabel('ACTIVE', undefined, false, false), 'ACTIVE');
  assert.equal(seatLabel('FOLDED', undefined, false, false), 'FOLDED');
});

test('unit | a late reveal cannot restore private cards after focus loss or an action', () => {
  const gate = handoffGate();
  const ticket = gate.begin(turn);
  gate.conceal();
  assert.equal(gate.accepts(ticket, turn), false);
  const next = gate.begin(turn);
  assert.equal(gate.accepts(next, turn), true);
  assert.equal(gate.accepts(ticket, turn), false);
});

test('unit | a response for another engine, hand, revision or actor cannot reveal cards', () => {
  const gate = handoffGate();
  const ticket = gate.begin(turn);
  for (const changed of [{ engineId: 'engine-b' }, { handId: 'hand-8' }, { revision: 3 }, { actor: 4 }]) {
    assert.equal(gate.accepts(ticket, { ...turn, ...changed }), false);
  }
});

test('unit | public replies cannot overwrite a newer snapshot from this engine', () => {
  const current = { ...turn, sequence: 12 };
  assert.equal(acceptsSnapshot(current, { ...current, sequence: 11 }), false);
  assert.equal(acceptsSnapshot(current, { ...current, sequence: 12 }), true);
  assert.equal(acceptsSnapshot(current, { ...current, sequence: 13 }), true);
  assert.equal(acceptsSnapshot(current, { ...current, engineId: 'expired', sequence: 40 }), false);
});

test('unit | a delayed private-owner snapshot cannot undo concealment on the same turn', () => {
  const revealed = { ...turn, sequence: 7, privateOwner: 'north' };
  const concealed = { ...turn, sequence: 10 };

  assert.equal(acceptsSnapshot(revealed, concealed), true);
  assert.equal(acceptsSnapshot(concealed, revealed), false);
});

test('unit | public snapshots discard the private hand and its display lifetime', () => {
  const state = { ...turn, hole, cards: hole, pot: '100', validForMillis: 1_800_000 };
  assert.deepEqual(publicSnapshot(state), { ...turn, pot: '100' });
  assert.equal(state.cards.length, 2);
});

test('unit | raise-to validates inclusive integer boundaries beyond Number precision', () => {
  const min = '9007199254740993';
  const max = '9007199254740995';
  for (const good of [min, '9007199254740994', max]) assert.equal(validTarget(good, min, max), true);
  for (const bad of ['9007199254740992', '9007199254740996', '', '-1', '1.5', '1e18', ' 42']) {
    assert.equal(validTarget(bad, min, max), false);
  }
});

test('integration | chip text preserves exact signed values in the configured locales', () => {
  assert.equal(chipText('9007199254740995', 'en'), '9,007,199,254,740,995');
  assert.equal(chipText('-1520', 'zh'), '-1,520');
});

test('integration | duplicate display names are disambiguated by physical seat, including public actions', () => {
  const game = { players: [
    { playerId: 'a', type: 'HUMAN', seat: 0, name: 'Alex' },
    { playerId: 'b', type: 'HUMAN', seat: 2, name: 'Alex' },
    { playerId: 'c', type: 'BOT', seat: 1, name: 'Bot 2' },
  ], lastAction: { playerId: 'b', name: 'Alex' } };
  const view = seatedNames(game, 'en');
  assert.deepEqual(view.players.map(p => p.name), ['Alex (Seat 1)', 'Alex (Seat 3)', 'Bot 2']);
  assert.equal(view.lastAction.name, 'Alex (Seat 3)');
  assert.equal(seatedNames(game, 'zh').players[2].name, '电脑 2');
  assert.equal(game.players[0].name, 'Alex');
});

test('unit | slider endpoints and intermediate positions preserve exact legal chip targets', () => {
  const min = 9007199254740993n;
  const small = wagerScale(String(min), String(min + 2n));
  assert.equal(small.steps, 2);
  assert.equal(small.targetAt(1), String(min + 1n));
  assert.equal(small.positionOf(''), 0);
  const max = '9223372036854775807';
  const wide = wagerScale(String(min), max);
  assert.equal(wide.targetAt(0), String(min));
  assert.equal(wide.targetAt(wide.steps), max);
  let previous = min - 1n;
  for (let step = 0; step <= wide.steps; step++) {
    const target = wide.targetAt(step);
    assert.ok(BigInt(target) > previous);
    assert.equal(wide.positionOf(target), step);
    previous = BigInt(target);
  }
  const fixed = wagerScale('35', '35');
  assert.equal(fixed.steps, 0);
  assert.equal(fixed.targetAt(0), '35');
  assert.equal(fixed.positionOf('35'), 0);
});
