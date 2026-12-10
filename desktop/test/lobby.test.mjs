import test from 'node:test';
import assert from 'node:assert/strict';
import * as lobby from '../src/lobby-model.mjs';

test('unit | signed-in seats send their physical positions and optional buy-ins for Java to resolve', () => {
  const seats = [
    {accountId: 'a', name: 'Alice', buyIn: ''}, {}, {},
    {accountId: 'b', name: 'Bob', buyIn: '400'}, {}, {},
  ];
  assert.deepEqual(lobby.lobbyEntries(seats), [
    {accountId: 'a', seat: 0}, {accountId: 'b', buyIn: '400', seat: 3},
  ]);
});

test('unit | occupying a seat keeps private account data out of the roster', () => {
  const seats = lobby.emptySeats(6);
  assert.equal(seats.length, 6);
  const account = {accountId: 'a', name: 'Alice', balance: '900', history: ['private'], metrics: {}};
  assert.deepEqual(lobby.occupy(seats, 0, account), {accountId: 'a', name: 'Alice', buyIn: ''});
});

test('unit | one account can unlock its own seat but cannot occupy a second', () => {
  const seats = lobby.emptySeats(6);
  const account = {accountId:'a', name:'Alice'};
  seats[0] = {...lobby.occupy(seats, 0, account), buyIn:'429'};
  assert.equal(lobby.occupy(seats, 0, account).buyIn, '429');
  assert.throws(() => lobby.occupy(seats, 5, account), /duplicate/);
});

test('unit | only unoccupied slots can be removed when changing the local player count', () => {
  const seats = lobby.emptySeats(6);
  assert.equal(lobby.minimumPlayerCount(seats), 1);
  seats[2] = {accountId:'a', name:'Alice', buyIn:''};
  assert.equal(lobby.minimumPlayerCount(seats), 3);
});

test('unit | same-name login choices keep distinct identifiers even when one account is seated', () => {
  const profiles = [
    {accountId:'common-0001', name:'Jules'}, {accountId:'common-0002', name:'Jules'}, {accountId:'s', name:'Sam'}
  ];
  const seats = lobby.emptySeats(6);
  const labels = () => lobby.availableProfiles(profiles, seats).map(p => [p.accountId, p.label]);
  assert.deepEqual(labels(), [
    ['common-0001','Jules · common-0001'], ['common-0002','Jules · common-0002'], ['s','Sam']
  ]);
  seats[1] = {...profiles[0], buyIn:''};
  assert.deepEqual(labels(), [['common-0002','Jules · common-0002'], ['s','Sam']]);
});

test('unit | ready hands the computer to the next unready human and skips bot seats', () => {
  const seats = lobby.emptySeats(6);
  seats[1] = {accountId:'p2', name:'P2', buyIn:'400'};
  assert.equal(lobby.nextUnreadySeat(seats, 3, 1), 2);
  seats[2] = {accountId:'p3', name:'P3', buyIn:'800'};
  assert.equal(lobby.nextUnreadySeat(seats, 3, 2), 0);
  seats[0] = {accountId:'p1', name:'P1', buyIn:'500'};
  assert.equal(lobby.nextUnreadySeat(seats, 3, 0), 0);
  assert.equal(lobby.nextUnreadySeat(seats, 1, 0), 0);
});

test('integration | each guest can move to any open chair, retaining their identity and buy-in', () => {
  const seats = lobby.emptySeats(6);
  seats[0] = {accountId:'a', name:'A', buyIn:'400'};
  seats[1] = {accountId:'b', name:'B', buyIn:'600'};
  const original = [0,1,2,3,4,5];
  assert.equal(lobby.choosePosition(original,seats,0,1),original);
  for (const chair of [0,2,3,4,5]) {
    const selected = lobby.choosePosition(original,seats,0,chair);
    assert.deepEqual(lobby.lobbyEntries(seats,selected), [
      {accountId:'a',buyIn:'400',seat:chair}, {accountId:'b',buyIn:'600',seat:1}
    ]);
    assert.equal(new Set(selected).size,6);
  }
  seats[1] = lobby.emptySeats(6)[1];
  assert.equal(lobby.choosePosition(original,seats,0,1)[0],1);
});
