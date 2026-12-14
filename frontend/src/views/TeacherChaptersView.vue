<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { api, isMock } from '../api';
import { chapterApi, type Chapter, type Generation, type ExerciseDifficulty } from '../api/chapters';
import type { Language, Library } from '../api/types';
import { dateTime } from '../lib/format';
import { languageLabel } from '../lib/problemCode';
import AsyncState from '../components/AsyncState.vue';

const props = defineProps<{ initialLibraryId?: string }>();
const chapters = ref<Chapter[]>([]);
const chapterId = ref('');
const chapter = computed(() => chapters.value.find(row => row.id === chapterId.value));
const dimensionId = ref('');
const libraries = ref<Library[]>([]);
const libraryQuery = ref('');
const libraryPage = ref(1);
const libraryTotal = ref(0);
const libraryId = ref('');
const language = ref<Language>('C17');
const difficulty = ref<ExerciseDifficulty>('BASIC');
const difficultyLabels: Record<ExerciseDifficulty, string> = { BASIC: '基础', STANDARD: '标准', ADVANCED: '进阶' };
const jobs = ref<Generation[]>([]);
const loading = ref(false);
const error = ref('');
const libraryError = ref('');
const jobsError = ref('');
const submitError = ref('');
const loadingLibraries = ref(false);
const loadingJobs = ref(false);
const creatingJob = ref(false);
const chapterDialog = ref(false);
const chapterName = ref('');
const dimensionNames = ref('');
const createError = ref('');
const saving = ref(false);
const labels: Record<Generation['status'], string> = { QUEUED: '等待出题', RUNNING: '生成与校验中', COMPLETED: '校验通过', FAILED: '生成失败' };
const libraryNames = new Map<string, string>();
let pollTimer: ReturnType<typeof setTimeout>;
let jobRequest = 0;
let libraryRequest = 0;
let disposed = false;

async function load() {
  loading.value = true;
  error.value = '';
  try {
    const list = await chapterApi.teacherChapters();
    if (disposed) return;
    chapters.value = list;
    chapterId.value = chapter.value?.id || list[0]?.id || '';
  } catch (e) { error.value = (e as Error).message; }
  finally { loading.value = false; }
}
async function searchLibraries(query = '', pageNumber = 1) {
  if (pageNumber === 1) {
    libraryQuery.value = query;
    libraryPage.value = 1;
    libraryTotal.value = 0;
  }
  const request = ++libraryRequest;
  loadingLibraries.value = true;
  libraryError.value = '';
  try {
    const page = await api.libraries(pageNumber, query);
    if (request !== libraryRequest || disposed) return;
    libraries.value = pageNumber === 1 ? page.items : [...libraries.value, ...page.items];
    libraryPage.value = pageNumber;
    libraryTotal.value = page.total;
    for (const lib of page.items) libraryNames.set(lib.id, lib.title);
  } catch (e) { if (request === libraryRequest) libraryError.value = (e as Error).message; }
  finally { if (request === libraryRequest) loadingLibraries.value = false; }
}
async function loadLibrarySelection() {
  await searchLibraries();
  const id = props.initialLibraryId;
  if (!id || disposed || libraryId.value) return;
  try {
    if (!libraryNames.has(id)) {
      const library = await api.library(id);
      libraryNames.set(library.id, library.title);
    }
    if (!disposed && !libraryId.value) libraryId.value = id;
  } catch {
    if (!disposed && !libraryId.value) libraryError.value = '无法读取原题库，请重新选择存入题库。';
  }
}
function openCreate() {
  chapterName.value = ''; dimensionNames.value = ''; createError.value = ''; chapterDialog.value = true;
}
async function saveChapter() {
  if (saving.value) return;
  const title = chapterName.value.trim();
  const dimensions = dimensionNames.value.split(/\r?\n/).map(s => s.trim()).filter(Boolean);
  if (!title || !dimensions.length) { createError.value = '请填写章节名称及至少一个考查维度。'; return; }
  if (dimensions.length > 24 || dimensions.some(name => name.length > 150)) {
    createError.value = '每章最多设置 24 个维度，每个维度名称最多 150 字。';
    return;
  }
  if (new Set(dimensions).size !== dimensions.length) { createError.value = '同一章内的考查维度名称须各不相同。'; return; }
  saving.value = true; createError.value = '';
  try {
    const added = await chapterApi.create(title, dimensions);
    chapters.value = [...chapters.value, added];
    chapterId.value = added.id;
    chapterDialog.value = false;
    ElMessage.success('章节已创建');
  } catch (e) { createError.value = (e as Error).message; }
  finally { saving.value = false; }
}
async function loadJobs(id: string, initial = false) {
  clearTimeout(pollTimer);
  const request = ++jobRequest;
  if (!id) { loadingJobs.value = false; return; }
  if (initial) loadingJobs.value = true;
  jobsError.value = '';
  try {
    const rows = await chapterApi.generations(id);
    if (disposed || request !== jobRequest || chapterId.value !== id) return;
    jobs.value = rows;
    if (rows.some(job => ['QUEUED','RUNNING'].includes(job.status))) {
      pollTimer = setTimeout(() => { void loadJobs(id); }, 3000);
    }
  } catch (e) { if (request === jobRequest) jobsError.value = (e as Error).message; }
  finally { if (request === jobRequest) loadingJobs.value = false; }
}
watch(chapterId, id => {
  dimensionId.value = chapter.value?.dimensions[0]?.id ?? '';
  jobs.value = []; jobsError.value = ''; submitError.value = '';
  void loadJobs(id, true);
});
async function generate() {
  const id = chapterId.value;
  if (creatingJob.value || !id || !dimensionId.value || !libraryId.value) return;
  creatingJob.value = true;
  submitError.value = '';
  try {
    await chapterApi.generate(id, dimensionId.value, libraryId.value, language.value, difficulty.value);
    if (!disposed && chapterId.value === id) {
      ElMessage.success('已提交出题任务');
      await loadJobs(id);
    }
  } catch (e) { if (chapterId.value === id) submitError.value = (e as Error).message; }
  finally { creatingJob.value = false; }
}
onMounted(() => { if (!isMock) { void load(); void loadLibrarySelection(); } });
onBeforeUnmount(() => { disposed = true; ++jobRequest; ++libraryRequest; clearTimeout(pollTimer); });
</script>

<template>
  <div class="page teacher-chapters">
    <div class="page-heading"><h1>AI 出题</h1><el-button v-if="!isMock" @click="openCreate">新建章节</el-button></div>
    <p v-if="isMock" class="panel">请登录正式课堂创建章节并生成练习。</p>
    <AsyncState v-else :loading="loading" :error="error" @retry="load">
      <form class="panel generation-form" @submit.prevent="generate">
        <fieldset :disabled="creatingJob"><legend>生成练习题</legend>
          <label>章节<select v-model="chapterId" :disabled="!chapters.length"><option v-if="!chapters.length" value="">请先新建章节</option><option v-for="item in chapters" :key="item.id" :value="item.id">{{ item.title }}</option></select></label>
          <label>考查维度<select v-model="dimensionId" :disabled="!chapter"><option v-if="!chapter" value="">新建章节时填写考查维度</option><option v-for="dim in chapter?.dimensions" :key="dim.id" :value="dim.id">{{ dim.title }}</option></select></label>
          <label>存入题库<el-select v-model="libraryId" aria-label="存入题库" filterable remote reserve-keyword :remote-method="searchLibraries"
            :loading="loadingLibraries" placeholder="选择或搜索题库" :disabled="creatingJob">
            <el-option v-for="lib in libraries" :key="lib.id" :value="lib.id" :label="lib.title" />
            <el-option v-if="libraryId && !libraries.some(lib => lib.id === libraryId)" :value="libraryId" :label="libraryNames.get(libraryId) || libraryId" />
            <template v-if="libraries.length < libraryTotal" #footer>
              <el-button link :loading="loadingLibraries" @click="searchLibraries(libraryQuery, libraryPage + 1)">加载更多题库</el-button>
            </template>
          </el-select></label>
          <label>难度<select v-model="difficulty"><option v-for="(label, value) in difficultyLabels" :key="value" :value="value">{{ label }}</option></select></label>
          <label>语言<select v-model="language"><option value="C17">C</option><option value="CPP17">C++</option></select></label>
        </fieldset>
        <p v-if="libraryError" role="alert">{{ libraryError }} <el-button link @click="searchLibraries()">重新加载题库</el-button></p>
        <p v-else-if="!loadingLibraries && !libraries.length && !libraryId">可按名称搜索题库，或前往<RouterLink to="/teacher/problems">题库管理</RouterLink>创建。</p>
        <p>参考程序通过全部公开样例和隐藏测试点后，题目会存入所选题库，可在发布作业时选用。</p>
        <el-alert v-if="submitError" :title="submitError" type="error" :closable="false" />
        <el-button type="primary" native-type="submit" :loading="creatingJob" :disabled="!libraryId || !dimensionId">生成一道练习题</el-button>
      </form>
      <section v-if="chapter" class="jobs">
        <div class="section-bar"><h2>本章出题记录</h2><el-button link :disabled="loadingJobs" @click="loadJobs(chapterId, true)">刷新</el-button></div>
        <AsyncState :loading="loadingJobs" :error="jobsError" :empty="!jobs.length" empty-text="本章暂无出题记录。" @retry="loadJobs(chapterId, true)">
          <ul class="jobs-list">
            <li v-for="job in jobs" :key="job.id">
              <div><strong>{{ chapter?.dimensions.find(d => d.id === job.dimensionId)?.title || '章节练习' }}</strong>
                <small>{{ dateTime(job.createdAt) }} · {{ languageLabel(job.language) }}<template v-if="job.difficulty"> · {{ difficultyLabels[job.difficulty] }}</template></small></div>
              <div class="job-status"><span :class="{ success: job.status === 'COMPLETED', danger: job.status === 'FAILED' }">{{ labels[job.status] }}</span>
                <small v-if="job.status === 'COMPLETED' && job.inLibrary === false">题目已移出题库</small>
                <small v-else-if="job.message">{{ job.message }}</small>
                <RouterLink v-if="job.status === 'COMPLETED' && job.inLibrary !== false" :to="'/teacher/problems/'+encodeURIComponent(job.libraryId)">查看题库 →</RouterLink></div>
            </li>
          </ul>
        </AsyncState>
      </section>
    </AsyncState>
    <el-dialog v-model="chapterDialog" title="新建章节" width="465px" :close-on-click-modal="false">
      <form id="new-chapter-form" @submit.prevent="saveChapter">
        <label>章节名称<input v-model="chapterName" required maxlength="200" autofocus placeholder="例如：查找"></label>
        <label>考查维度（每行一个）<textarea v-model="dimensionNames" required rows="4" placeholder="查找区间的更新&#10;重复元素的边界处理"></textarea></label>
        <el-alert v-if="createError" :title="createError" type="error" :closable="false" />
      </form>
      <template #footer><el-button @click="chapterDialog = false">取消</el-button><el-button type="primary" native-type="submit" form="new-chapter-form" :loading="saving">创建章节</el-button></template>
    </el-dialog>
  </div>
</template>

<style scoped>
.generation-form { max-width: 960px; }
fieldset { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 16px 24px; border: 0; padding: 0; margin: 0; }
legend { padding: 0; font-size: 17px; font-weight: 600; margin-bottom: 15px; }
label { display: grid; gap: 5px; font-size: 13px; }
select, input, textarea { width: 100%; min-width: 0; border: 1px solid var(--border); border-radius: 4px; background: var(--surface); color: var(--text-primary); padding: 6px 9px; }
form > p { color: var(--text-secondary); font-size: 13px; margin: 15px 0; }
form a, .job-status a { color: var(--accent); text-decoration: underline; text-underline-offset: 3px; }
form > .el-alert { margin-bottom: 10px; }
.jobs { margin-top: 24px; }
.jobs-list { margin: 0; padding: 0; list-style: none; }
.jobs-list li { display: flex; align-items: baseline; justify-content: space-between; padding: 12px 0; gap: 12px; border-bottom: 1px solid var(--border); overflow-wrap: anywhere; }
.jobs-list small { display: block; color: var(--text-secondary); }
.job-status { text-align: right; }
#new-chapter-form { display: grid; gap: 14px; }
@media(max-width: 600px) { fieldset { grid-template-columns: minmax(0,1fr); } }
</style>
