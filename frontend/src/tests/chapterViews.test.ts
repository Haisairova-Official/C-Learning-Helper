// @vitest-environment happy-dom
import { createApp } from 'vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import ElementPlus from 'element-plus';
import MasteryRadar from '../components/MasteryRadar.vue';
import ChapterMasteryView from '../views/ChapterMasteryView.vue';
import ChapterScoringView from '../views/ChapterScoringView.vue';
import TeacherChaptersView from '../views/TeacherChaptersView.vue';
import type { Component } from 'vue';
import type { DimensionMastery, ScoringPolicy } from '../api/chapters';

const endpoints = vi.hoisted(() => ({
  studentChapters: vi.fn(), mastery: vi.fn(), policy: vi.fn(), savePolicy: vi.fn(), teacherChapters: vi.fn(),
  presets: vi.fn(), createPreset: vi.fn(), generations: vi.fn(), generate: vi.fn(), libraries: vi.fn(), library: vi.fn(), create: vi.fn(),
}));
vi.mock('../api/chapters', () => ({ chapterApi: endpoints }));
vi.mock('../api', () => ({ api: { libraries: endpoints.libraries, library: endpoints.library }, isMock: false }));
const dim = (id: string, score: number | null): DimensionMastery => ({ id, title: '维度' + id, score });
const chapter = { id: 'b', title: '查找', dimensions: [dim('边界', null), dim('区间', 8.2)] };
const policy: ScoringPolicy = {
  timingStart: 'OPEN', timingEnd: 'SUBMIT', timingMode: 'ACTIVE', crossSession: 'SUM', resultWeight: 80,
  speedWeight: 10, guidanceWeight: 10, targetMinutes: 20, guidanceLimit: 6, helpMultiplier: .35, recencyPower: 1, repeatPolicy: 'LATEST',
};
let cleanup = () => {};
afterEach(() => { cleanup(); vi.clearAllMocks(); });
async function mount(view: Component, props?: Record<string, unknown>) {
  const host = document.createElement('div');
  document.body.append(host);
  const router = createRouter({ history: createMemoryHistory(), routes: [
    { path: '/chapters/:chapterId?', component: view }, { path: '/teacher/problems/:id?', component: view },
  ] });
  await router.push('/chapters/b');
  const app = createApp(view, props).use(router).use(ElementPlus);
  app.mount(host);
  cleanup = () => { app.unmount(); host.remove(); };
  return host;
}
describe('chapter pages', () => {
  it('reads the selected chapter and renders unattempted dimensions without assigning zero', async () => {
    endpoints.studentChapters.mockResolvedValue([chapter]); endpoints.mastery.mockResolvedValue(chapter);
    const host = await mount(ChapterMasteryView);
    await vi.waitFor(() => expect(host.textContent).toContain('8.2'));
    expect(endpoints.mastery).toHaveBeenCalledWith('b');
    expect(host.querySelector('nav [aria-current="page"]')?.textContent).toBe('查找');
    expect(host.querySelectorAll('circle.value-dot')).toHaveLength(1);
    expect(host.querySelector('li')?.textContent).toContain('暂无记录');
  });
  it('represents a real zero with a dot and leaves gaps for missing dimensions', async () => {
    const host = await mount(MasteryRadar, { dimensions: [dim('a', 0), dim('b', null), dim('c', 8), dim('d', 5)] });
    expect(host.querySelectorAll('circle.value-dot')).toHaveLength(3);
    expect(host.querySelectorAll('line.edge')).toHaveLength(2);
    expect(host.querySelector('polygon.area')).toBeNull();
    expect(host.querySelector('li')?.textContent).toContain('0.0');
  });
  it('renders one dimension without manufacturing additional axes', async () => {
    const host = await mount(MasteryRadar, { dimensions: [dim('a', 4)] });
    expect(host.querySelectorAll('line.spoke')).toHaveLength(1);
    expect(host.querySelectorAll('line.edge')).toHaveLength(1);
  });
  it('edits the loaded scoring policy and guards against incomplete weight totals', async () => {
    endpoints.teacherChapters.mockResolvedValue([chapter]); endpoints.presets.mockResolvedValue([]);
    endpoints.policy.mockResolvedValue({ ...policy });
    const host = await mount(ChapterScoringView);
    await vi.waitFor(() => expect(host.querySelector('form')).toBeTruthy());
    const input = host.querySelector('input')!;
    const button = host.querySelector<HTMLButtonElement>('button[type="submit"]')!;
    input.value = '70'; input.dispatchEvent(new Event('input', { bubbles: true }));
    await vi.waitFor(() => expect(button.disabled).toBe(true));
    input.value = '80'; input.dispatchEvent(new Event('input', { bubbles: true }));
    const select = host.querySelector<HTMLSelectElement>('form select')!;
    select.value = 'EDIT'; select.dispatchEvent(new Event('change', { bubbles: true }));
    await vi.waitFor(() => expect(button.disabled).toBe(false));
    host.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true, bubbles: true }));
    await vi.waitFor(() => expect(endpoints.savePolicy).toHaveBeenCalledWith(chapter.id,{ ...policy, timingStart: 'EDIT', recencyWeights: null }));
  });
  it('loads twenty custom weights in order and saves only a strictly increasing valid set', async () => {
    const weights = Array.from({ length: 20 }, (_, i) => i + 1.5);
    endpoints.teacherChapters.mockResolvedValue([chapter]); endpoints.presets.mockResolvedValue([]);
    endpoints.policy.mockResolvedValue({ ...policy, recencyWeights: weights });
    const host = await mount(ChapterScoringView);
    await vi.waitFor(() => expect(host.querySelectorAll('.order-weights input')).toHaveLength(20));
    const inputs = [...host.querySelectorAll<HTMLInputElement>('.order-weights input')];
    expect(inputs.map(input => Number(input.value))).toEqual(weights);
    const submit = host.querySelector<HTMLButtonElement>('button[type="submit"]')!;
    const last = inputs[19];
    for (const invalid of ['19.5', '1000001', '0', '']) {
      last.value = invalid; last.dispatchEvent(new Event('input', { bubbles: true }));
      await vi.waitFor(() => expect(submit.disabled).toBe(true));
      host.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
      expect(endpoints.savePolicy).not.toHaveBeenCalled();
    }
    last.value = '30'; last.dispatchEvent(new Event('input', { bubbles: true }));
    await vi.waitFor(() => expect(submit.disabled).toBe(false));
    submit.click();
    await vi.waitFor(() => expect(endpoints.savePolicy).toHaveBeenCalledWith(chapter.id,{ ...policy, recencyWeights: [...weights.slice(0,19),30] }));
  });
  it('switches between exponent and custom weights while keeping the unsaved table on screen', async () => {
    endpoints.teacherChapters.mockResolvedValue([chapter]); endpoints.presets.mockResolvedValue([]);
    endpoints.policy.mockResolvedValue({ ...policy });
    const host = await mount(ChapterScoringView);
    await vi.waitFor(() => expect(host.querySelector('form')).toBeTruthy());
    const mode = [...host.querySelectorAll('select')].find(s => s.querySelector('option[value="CUSTOM"]'))!;
    const change = (v: string) => { mode.value = v; mode.dispatchEvent(new Event('change', { bubbles: true })); };
    change('CUSTOM');
    await vi.waitFor(() => expect(host.querySelectorAll('.order-weights input')).toHaveLength(20));
    const first = host.querySelector<HTMLInputElement>('.order-weights input')!;
    first.value = '0.75'; first.dispatchEvent(new Event('input', { bubbles: true }));
    change('POWER');
    await vi.waitFor(() => expect(host.querySelector('.order-weights')).toBeNull());
    host.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await vi.waitFor(() => expect(endpoints.savePolicy).toHaveBeenCalledWith(chapter.id,{ ...policy, recencyWeights: null }));
    change('CUSTOM');
    await vi.waitFor(() => expect(host.querySelector<HTMLInputElement>('.order-weights input')?.value).toBe('0.75'));
  });
  it('saves a named preset without updating its chapter and loads it into a second chapter', async () => {
    endpoints.teacherChapters.mockResolvedValue([chapter,{ ...chapter,id:'c',title:'数组' }]);
    const item = { id:'p', name:'实验课', policy:{ ...policy,targetMinutes:45 } };
    endpoints.presets.mockResolvedValue([]);
    endpoints.policy.mockResolvedValue({ ...policy }); endpoints.createPreset.mockResolvedValue(item);
    const host = await mount(ChapterScoringView);
    await vi.waitFor(() => expect(host.querySelector('form')).toBeTruthy());
    const button = (label:string) => [...host.querySelectorAll('button')].find(b => b.textContent?.trim() === label)!;
    expect(button('加载预设').disabled).toBe(true);
    expect(host.querySelector('.scope .preset-row select')?.textContent).toContain('暂无已保存的预设');
    expect(button('加载预设').parentElement).toBe(button('另存为预设').parentElement);
    button('另存为预设').click();
    await vi.waitFor(() => expect(host.querySelector('.preset-row input')).toBeTruthy());
    const name = host.querySelector<HTMLInputElement>('.preset-row input')!;
    name.value='实验课'; name.dispatchEvent(new Event('input',{bubbles:true})); await vi.waitFor(() => expect(button('保存预设').disabled).toBe(false));
    button('保存预设').click();
    await vi.waitFor(() => expect(endpoints.createPreset).toHaveBeenCalledWith('实验课',{ ...policy,recencyWeights:null }));
    expect(endpoints.savePolicy).not.toHaveBeenCalled();
    await vi.waitFor(() => expect(button('加载预设').disabled).toBe(false));
    const select=host.querySelector<HTMLSelectElement>('[aria-label="评分章节"]')!;
    select.value='c'; select.dispatchEvent(new Event('change',{bubbles:true}));
    await vi.waitFor(() => expect(endpoints.policy).toHaveBeenCalledWith('c'));
    await vi.waitFor(() => expect(host.querySelector('.scope .preset-row select')).toBeTruthy());
    const preset=host.querySelector<HTMLSelectElement>('.scope .preset-row select')!;
    preset.value='p'; preset.dispatchEvent(new Event('change',{bubbles:true}));
    await vi.waitFor(() => expect(button('加载预设').disabled).toBe(false));
    button('加载预设').click();
    await vi.waitFor(() => expect(host.querySelector<HTMLInputElement>('input[max="10080"]')?.value).toBe('45'));
    expect(endpoints.savePolicy).not.toHaveBeenCalled();
    button('保存本章设置').click();
    await vi.waitFor(() => expect(endpoints.savePolicy).toHaveBeenCalledWith('c',{ ...item.policy,recencyWeights:null }));
  });
  it('creates a chapter from the dialog and submits a generation with the chosen dimension and library', async () => {
    endpoints.teacherChapters.mockResolvedValue([]);
    endpoints.libraries.mockResolvedValue({ items: [{ id: 'lib', title: '查找练习', problemCount: 0 }], total: 1 });
    endpoints.generations.mockResolvedValue([]);
    endpoints.create.mockResolvedValue(chapter);
    endpoints.generate.mockResolvedValue({ id: 'job', status: 'QUEUED' });
    const host = await mount(TeacherChaptersView);
    const byText = (scope: ParentNode, text: string) => [...scope.querySelectorAll('button')].find(b => b.textContent?.trim() === text)!;
    byText(host, '新建章节').click();
    await vi.waitFor(() => expect(document.querySelector('#new-chapter-form')).not.toBeNull());
    const form = document.querySelector<HTMLFormElement>('#new-chapter-form')!;
    const name = form.querySelector('input')!, dims = form.querySelector('textarea')!;
    name.value = '查找'; name.dispatchEvent(new Event('input', { bubbles: true }));
    dims.value = '边界\n区间'; dims.dispatchEvent(new Event('input', { bubbles: true }));
    byText(document, '创建章节').click();
    await vi.waitFor(() => expect(endpoints.create).toHaveBeenCalledWith('查找', ['边界', '区间']));
    await vi.waitFor(() => expect(host.querySelector('.generation-form')).not.toBeNull());
    host.querySelector<HTMLElement>('.el-select__wrapper')!.click();
    await vi.waitFor(() => expect(document.querySelector('.el-select-dropdown__item')).not.toBeNull());
    document.querySelector<HTMLElement>('.el-select-dropdown__item')!.click();
    await vi.waitFor(() => expect(byText(host, '生成一道练习题').disabled).toBe(false));
    byText(host, '生成一道练习题').click();
    await vi.waitFor(() => expect(endpoints.generate).toHaveBeenCalledWith('b','边界','lib','C17','BASIC'));
  });
  it('keeps the originating library selected even before the first chapter exists', async () => {
    endpoints.teacherChapters.mockResolvedValue([]);
    endpoints.libraries.mockResolvedValue({ items: [{ id: 'lib', title: '循环练习' }], total: 1 });
    const host = await mount(TeacherChaptersView, { initialLibraryId: 'lib' });
    await vi.waitFor(() => expect(host.querySelector('.el-select__selected-item')?.parentElement?.textContent).toContain('循环练习'));
    expect(host.querySelector('h1')?.textContent).toBe('AI 出题');
    expect(host.querySelector('select')?.selectedOptions[0]?.textContent).toBe('请先新建章节');
    expect(host.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(true);
    expect(endpoints.library).not.toHaveBeenCalled();
    expect(endpoints.generate).not.toHaveBeenCalled();
  });
  it('submits to the originating library when it is outside the first results page', async () => {
    endpoints.teacherChapters.mockResolvedValue([chapter]);
    endpoints.generations.mockResolvedValue([]);
    endpoints.libraries.mockResolvedValue({ items: [], total: 0 });
    endpoints.library.mockResolvedValue({ id: 'other', title: '递归练习', problems: [] });
    const host = await mount(TeacherChaptersView, { initialLibraryId: 'other' });
    await vi.waitFor(() => expect(host.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(false));
    expect(endpoints.library).toHaveBeenCalledWith('other');
    const level = [...host.querySelectorAll('select')].find(select => [...select.options].some(o => o.value === 'ADVANCED'))!;
    level.value = 'ADVANCED';
    level.dispatchEvent(new Event('change', { bubbles: true }));
    host.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await vi.waitFor(() => expect(endpoints.generate).toHaveBeenCalledWith('b', '边界', 'other', 'C17', 'ADVANCED'));
  });
  it('shows the verified task and a link to its destination library', async () => {
    endpoints.teacherChapters.mockResolvedValue([chapter]);
    endpoints.libraries.mockResolvedValue({ items: [{ id: 'lib', title: '查找练习', problemCount: 1 }] });
    endpoints.generations.mockResolvedValue([{ id: 'j1', status: 'COMPLETED', dimensionId: '边界', libraryId: 'lib', language: 'C17', createdAt: '2026-11-23T00:00:00Z', problemId: 'p1', message: '' }]);
    const host = await mount(TeacherChaptersView);
    await vi.waitFor(() => expect(host.textContent).toContain('校验通过'));
    expect(endpoints.generations).toHaveBeenCalledWith('b');
    expect(host.querySelector('.job-status a')?.getAttribute('href')).toBe('/teacher/problems/lib');
  });
});
