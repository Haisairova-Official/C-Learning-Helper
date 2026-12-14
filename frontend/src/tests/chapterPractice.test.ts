import { describe, expect, it, vi } from 'vitest';
import { practiceSession } from '../lib/practiceSession';
import type { PracticeEvent, PracticeStatus } from '../api/chapters';

const status: PracticeStatus = { chapterId: 'chapter', chapterTitle: '查找', dimensionTitle: '边界', helpAvailable: false };

describe('practice page clock', () => {
  it('sends only the first edit per foreground interval and coalesces outstanding ticks', async () => {
    const send = vi.fn(async (_event: PracticeEvent) => status);
    const session = practiceSession(send, vi.fn(), vi.fn());
    await session.setActive(true);
    await Promise.all([session.edit(), session.edit(), session.tick(), session.tick()]);
    await session.setActive(false);
    await Promise.all([session.tick(), session.edit()]);
    await session.setActive(true);
    await session.edit();
    await session.close();
    expect(send.mock.calls.map(([event]) => event)).toEqual(['OPEN', 'EDIT', 'TICK', 'PAUSE', 'OPEN', 'EDIT', 'PAUSE']);
  });
  it('sends a fresh edit when a submission has stopped the previous attempt', async () => {
    const send = vi.fn(async (_event: PracticeEvent) => status);
    const session = practiceSession(send, vi.fn(), vi.fn());
    void session.setActive(true);
    void session.edit();
    await session.flushed();
    expect(send.mock.calls.map(([event]) => event)).toEqual(['OPEN', 'EDIT']);
    session.armEdit();
    await session.edit();
    expect(send.mock.calls.map(([event]) => event)).toEqual(['OPEN', 'EDIT', 'EDIT']);
  });
  it('retries missing open or edit on the next pulse after a connection failure', async () => {
    const send = vi.fn(async (_event: PracticeEvent) => status);
    send.mockRejectedValueOnce(new Error('offline'));
    const fail = vi.fn();
    const session = practiceSession(send, vi.fn(), fail);
    await session.setActive(true);
    send.mockResolvedValueOnce(status).mockRejectedValueOnce(new Error('offline'));
    await session.edit();
    await session.tick();
    expect(send.mock.calls.map(([event]) => event)).toEqual(['OPEN', 'OPEN', 'EDIT', 'EDIT', 'TICK']);
    expect(fail).toHaveBeenCalledTimes(2);
  });
  it('pauses after an in-flight open without exposing a stale response to the next question', async () => {
    let release!: (value: PracticeStatus) => void;
    const send = vi.fn(async (_event: PracticeEvent) => status);
    send.mockReturnValueOnce(new Promise(resolve => { release = resolve; }));
    const receive = vi.fn();
    const session = practiceSession(send, receive, vi.fn());
    void session.setActive(true);
    await Promise.resolve();
    const closed = session.close();
    release(status);
    await closed;
    expect(send.mock.calls.map(([event]) => event)).toEqual(['OPEN','PAUSE']);
    expect(receive).not.toHaveBeenCalled();
  });
});
