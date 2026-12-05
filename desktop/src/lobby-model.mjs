export function emptySeats(capacity) {
  return Array.from({length: capacity}, () => ({id: '', name: '', buyIn: ''}));
}

export function occupy(seats, slot, {id, name}) {
  if (seats.some((seat, index) => seat.id === id && index !== slot)) {
    throw new Error('duplicate');
  }
  return {id, name, buyIn: seats[slot].buyIn};
}

export function lobbyEntries(seats, positions = seats.map((_, index) => index)) {
  return seats.flatMap(({id, buyIn}, slot) => id
    ? [{id, seat:positions[slot], ...(buyIn && {buyIn})}]
    : []);
}

export function choosePosition(positions, seats, slot, position) {
  const previous = positions.indexOf(position);
  if (previous < 0 || (previous !== slot && seats[previous].id)) return positions;
  const next = [...positions];
  next[previous] = positions[slot];
  next[slot] = position;
  return next;
}

export function minimumPlayerCount(seats) {
  return Math.max(1, seats.findLastIndex(seat => seat.id) + 1);
}

export { formatChips } from './locales.mjs';

export function availableProfiles(profiles, seats) {
  const names = new Set();
  const repeated = new Set();
  for (const {name} of profiles) {
    if (names.has(name)) repeated.add(name);
    names.add(name);
  }
  return profiles.filter(profile => !seats.some(seat => seat.id === profile.id))
    .map(({id, name}) => ({id, label: repeated.has(name) ? name + ' · ' + id : name}));
}

export function nextUnreadySeat(seats, count, current) {
  for (let offset = 1; offset < count; offset++) {
    const index = (current + offset) % count;
    if (!seats[index].buyIn) return index;
  }
  return current;
}
