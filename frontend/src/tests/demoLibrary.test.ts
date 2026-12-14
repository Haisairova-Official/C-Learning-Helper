// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest';
import { reactive } from 'vue';
import { mockApi } from '../api/mock';

describe('offline library management', () => {
  it('lists, searches, creates, renames and edits through the same simulated session', async () => {
    await mockApi.login('admin', '');
    const seed = (await mockApi.libraries()).items[0]!;
    const template = (await mockApi.library(seed.id)).problems[0]!;
    const created = await mockApi.createLibrary('新题库');
    await mockApi.renameLibrary(created.id, '验证题库');
    const draft = reactive({ ...template, id: '', title: '新练习' });
    const p = await mockApi.saveLibraryProblem(created.id, { ...draft });
    await mockApi.saveLibraryProblem(created.id, { ...p, title: '更新后的练习' });
    await mockApi.addLibraryProblems(created.id, [template.id, template.id]);
    expect((await mockApi.libraries(1, '验证题库')).items).toEqual([{ ...created, title: '验证题库', problemCount: 2 }]);
    expect((await mockApi.library(created.id)).problems.some(row => row.title === '更新后的练习')).toBe(true);
    await mockApi.login('student', '');
    await expect(mockApi.library(created.id)).rejects.toMatchObject({ status: 403 });
    await expect(mockApi.deleteLibrary(created.id)).rejects.toMatchObject({ status: 403 });
    await mockApi.login('admin', '');
    await mockApi.removeLibraryProblem(created.id, template.id);
    expect((await mockApi.library(seed.id)).problems.some(row => row.id === template.id)).toBe(true);
    await mockApi.deleteLibrary(created.id);
    await expect(mockApi.library(created.id)).rejects.toMatchObject({ status: 404 });
    await mockApi.logout();
    await expect(mockApi.libraries()).rejects.toMatchObject({ status: 401 });
  });
});
