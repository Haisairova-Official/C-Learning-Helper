import type { PracticeEvent, PracticeStatus } from '../api/chapters';

// Server timestamps are authoritative. Serialize transitions so an older tick
// cannot reopen a session after it has been paused.
export function practiceSession(
  send: (event: PracticeEvent) => Promise<PracticeStatus>,
  receive: (value: PracticeStatus) => void,
  fail: (error: unknown) => void,
) {
  let active = false;
  let edited = false;
  let stopped = false;
  let needsOpen = false;
  let needsEdit = false;
  let queue: Promise<void> = Promise.resolve();
  let tickQueued = false;

  function append(event: PracticeEvent) {
    queue = queue.then(async () => {
      if (event === 'TICK') tickQueued = false;
      try {
        if (event === 'OPEN') { needsOpen = true; needsEdit = false; }
        if (event === 'EDIT') needsEdit = true;
        if (event !== 'PAUSE' && needsOpen) {
          const status = await send('OPEN');
          needsOpen = false;
          if (!stopped) receive(status);
          if (event === 'OPEN') return;
        }
        if (event !== 'PAUSE' && needsEdit) {
          const status = await send('EDIT');
          needsEdit = false;
          if (!stopped) receive(status);
          if (event === 'EDIT') return;
        }
        const status = await send(event);
        if (!stopped) receive(status);
      } catch (error) {
        if (!stopped) fail(error);
      }
    });
    return queue;
  }

  function setActive(next: boolean) {
    if (stopped || next === active) return queue;
    active = next;
    if (next) edited = false;
    return append(next ? 'OPEN' : 'PAUSE');
  }
  return {
    setActive,
    flushed: () => queue,
    armEdit() { edited = false; },
    edit() {
      if (stopped || !active || edited) return queue;
      edited = true;
      return append('EDIT');
    },
    tick() {
      if (stopped || !active || tickQueued) return queue;
      tickQueued = true;
      return append('TICK');
    },
    close() {
      const last = setActive(false);
      stopped = true;
      return last;
    },
  };
}
