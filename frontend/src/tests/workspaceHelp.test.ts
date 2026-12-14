// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, nextTick } from 'vue';
import { createMemoryHistory, createRouter } from 'vue-router';
import ElementPlus from 'element-plus';
import WorkspaceView from '../views/WorkspaceView.vue';
import { actor } from '../auth';
import { workspaceAi } from '../aiWorkspace';
import type { Problem } from '../api/types';

const io = vi.hoisted(() => ({
  aiProvider: vi.fn(), problem: vi.fn(), assignment: vi.fn(), submissions: vi.fn(), analyse: vi.fn(), analysis: vi.fn(),
  pulse: vi.fn(), questionChapter: vi.fn(),
}));
vi.mock('../api', () => ({ api: io, isMock: false }));
vi.mock('../api/chapters', () => ({ chapterApi: io }));
vi.mock('../components/CodeEditor.vue', () => ({ default: { props: ['modelValue'], template: '<textarea :value="modelValue"></textarea>' } }));
const question: Problem = {
  id: 'p', versionId: 'v', title: '区间更新', statement: '', inputDescription: '', outputDescription: '',
  samples: [], timeLimitMs: 1000, memoryLimitMb: 64, codeLimitBytes: 16384, maxScore: 100,
  problemType: 'PROGRAM', language: 'C17', functionSignature: '', starterCode: 'int main(void) { }',
};
const context = { chapterId: 'chapter', chapterTitle: '查找', dimensionTitle: '区间更新' };
let cleanup = () => {};
afterEach(() => { cleanup(); vi.restoreAllMocks(); vi.clearAllMocks(); actor.value = null; });
async function mount(helpAvailable: boolean, aiEnabled = true) {
  actor.value = { id: 'student', role: 'STUDENT' };
  io.aiProvider.mockResolvedValue({ providerMode: 'SCHOOL' });
  io.questionChapter.mockResolvedValue(context);
  io.problem.mockResolvedValue(question);
  io.assignment.mockResolvedValue({ id: 'a', title: '查找练习', aiEnabled, problems: [question] });
  io.submissions.mockResolvedValue({ items: [] });
  io.pulse.mockResolvedValue({ ...context, helpAvailable });
  io.analyse.mockResolvedValue({ id: 'h', status: 'RUNNING', codeHash: 'abc' });
  io.analysis.mockResolvedValue({ id: 'h', status: 'COMPLETED', summary: '请核对区间的右边界。', findings: [] });
  vi.spyOn(document, 'hasFocus').mockReturnValue(true);
  const router = createRouter({ history: createMemoryHistory(), routes: [
    { path: '/assignments/:assignmentId/problems/:problemId', component: WorkspaceView },
    { path: '/chapters/:id?', component: { template: '<main />' } }, { path: '/', component: { template: '<main />' } },
  ] });
  await router.push('/assignments/a/problems/p');
  const host = document.createElement('div'); document.body.append(host);
  const app = createApp(WorkspaceView).use(ElementPlus).use(router);
  app.mount(host); cleanup = () => { app.unmount(); host.remove(); };
  await vi.waitFor(() => expect(host.querySelector('#problem-title')?.textContent).toBe('区间更新'));
  return host;
}
const button = (root: ParentNode, name: string) => [...root.querySelectorAll('button')].find(row => row.textContent?.trim() === name);
describe('workspace direct help', () => {
  it('shows the section tag and ordinary AI when the server has not unlocked direct help', async () => {
    const host = await mount(false);
    expect(host.querySelector('.chapter-dimension a')?.textContent).toBe('查找');
    expect(button(host, 'AI 排错')).toBeDefined();
    expect(button(host, '帮帮我！')).toBeUndefined();
    expect(io.analyse).not.toHaveBeenCalled();
  });
  it('keeps both controls closed when the assignment disables AI', async () => {
    const host = await mount(true, false);
    expect(button(host, 'AI 排错')).toBeUndefined();
    expect(button(host, '帮帮我！')).toBeUndefined();
  });
  it('sends a direct request only after confirming the scoring effect and refreshes eligibility on collection', async () => {
    const host = await mount(true);
    button(host, '帮帮我！')!.click();
    await vi.waitFor(() => expect(document.body.textContent).toContain('正式评测仍按测试点计分'));
    expect(io.analyse).not.toHaveBeenCalled();
    button(document, '继续独立作答')!.click();
    await nextTick();
    expect(io.analyse).not.toHaveBeenCalled();
    button(host, '帮帮我！')!.click();
    await nextTick();
    button(document, '确认获取帮助')!.click();
    await vi.waitFor(() => expect(workspaceAi.analysis?.summary).toContain('右边界'));
    expect(io.analyse).toHaveBeenCalledWith(expect.objectContaining({ directHelp: true, assignmentId: 'a', problemVersionId: 'v' }));
    expect(io.pulse).toHaveBeenCalledWith(expect.objectContaining({ problemId: 'p', tabId: expect.any(String) }), 'TICK');
  });
});
