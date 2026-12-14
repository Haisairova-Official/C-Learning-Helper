// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, nextTick } from 'vue';
import { createMemoryHistory, createRouter } from 'vue-router';
import ElementPlus from 'element-plus';
import AssignmentsView from '../views/AssignmentsView.vue';
import type { Assignment, ProblemProgress } from '../api/types';

const assignments = vi.hoisted(() => vi.fn());
vi.mock('../api', () => ({ api: { assignments } }));

function chapter(id: string, daysUntilDue: number, statuses: ProblemProgress['status'][]): Assignment {
  return {
    id, title: id, state: 'PUBLISHED', className: '演示班',
    opensAt: new Date(Date.now() - 20 * 86400000).toISOString(),
    closesAt: new Date(Date.now() + daysUntilDue * 86400000).toISOString(),
    completedCount: statuses.filter(s => s === 'ACCEPTED').length, score: 0, maxScore: statuses.length * 10,
    problems: statuses.map((status, index) => ({
      id: 'p' + index, versionId: 'v' + index, title: '练习 ' + index, maxScore: 10,
      progress: { status, bestScore: status === 'PARTIAL' ? 5 : null, pending: status === 'PENDING' },
    })),
  };
}

let cleanup = () => {};
afterEach(() => cleanup());
async function mount(rows: Assignment[]) {
  assignments.mockResolvedValue({ items: rows });
  const router = createRouter({ history: createMemoryHistory(), routes: [
    { path: '/', component: AssignmentsView },
    { path: '/assignments/:assignmentId/problems/:problemId', name: 'workspace', component: { template: '<div />' } },
  ] });
  await router.push('/');
  const host = document.createElement('div');
  document.body.append(host);
  const app = createApp(AssignmentsView).use(router).use(ElementPlus);
  app.mount(host);
  cleanup = () => { app.unmount(); host.remove(); };
  await nextTick();
  await nextTick();
  return host;
}

describe('assignment book', () => {
  it('opens the nearest actionable assignment and skips accepted or pending problems', async () => {
    const host = await mount([
      chapter('closed', -1, ['WRONG']), chapter('later', 8, ['UNSUBMITTED']),
      chapter('done', 1, ['ACCEPTED']), chapter('soon', 3, ['ACCEPTED', 'PENDING', 'PARTIAL']),
    ]);
    const next = host.querySelector<HTMLAnchorElement>('.next-task');
    expect(next?.getAttribute('href')).toBe('/assignments/soon/problems/p2');
    expect(next?.textContent).toContain('继续作答');
    expect(host.querySelector('.chapter.open ol')?.children.length).toBe(3);
  });

  it('keeps the problem directory available when the assignment is complete or closed', async () => {
    const host = await mount([chapter('done', 1, ['ACCEPTED']), chapter('closed', -1, ['WRONG'])]);
    expect(host.querySelector('.next-task')).toBeNull();
    const closed = Array.from(host.querySelectorAll<HTMLButtonElement>('h2 button')).find(b => b.textContent?.includes('closed'))!;
    closed.click();
    await nextTick();
    expect(closed.getAttribute('aria-expanded')).toBe('true');
    expect(host.querySelector('.chapter.open .index-row')?.getAttribute('href')).toBe('/assignments/closed/problems/p0');
    expect(host.querySelector('.next-task')).toBeNull();
  });
});
