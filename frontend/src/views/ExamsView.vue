<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { api, isMock } from '../api';
import { examApi, type Exam, type ExamMode, type ExamGrade, type ExamStatus } from '../api/exams';
import type { Classroom, Library, Page } from '../api/types';
import { assignmentTime } from '../lib/format';
import AsyncState from '../components/AsyncState.vue';

const props = defineProps<{ manager?: boolean }>();
const router = useRouter();
const exams = ref<Exam[]>([]), loading = ref(true), error = ref('');
const dialog = ref(false), busy = ref(false), formError = ref(''), entering = ref('');
const classes = ref<Classroom[]>([]), libraries = ref<Library[]>([]);
const statusNames: Record<ExamStatus,string> = {
  UPCOMING:'待开考', OPEN:'已开放', CLOSED:'已结束', AVAILABLE:'待参加', ACTIVE:'作答中',
  SUBMITTED:'已交卷', EXPIRED:'到时收卷', ABSENT:'未参加',
};
function localTime(ms: number) {
  const d = new Date(ms);
  return new Date(ms - d.getTimezoneOffset()*60000).toISOString().slice(0,16);
}
function emptyForm() {
  return { title:'', classId:'', libraryId:'', mode:'UNIFIED' as ExamMode, durationMinutes:60,
    opensAt:localTime(Date.now()), closesAt:localTime(Date.now()+3600000) };
}
const form = ref(emptyForm());
let refreshTimer: ReturnType<typeof setInterval> | undefined;
let listing = 0;
async function load(quiet = false) {
  const serial = ++listing;
  if (!quiet) loading.value = true;
  try {
    const rows = await examApi.list();
    if (serial === listing) { exams.value = rows; error.value = ''; }
  } catch (e) { if (serial === listing) error.value = (e as Error).message; }
  finally { if (serial === listing) loading.value = false; }
}
async function all<T>(getPage: (page:number)=>Promise<Page<T>>) {
  const items:T[] = [];
  for (let page=1; ; page++) {
    const response = await getPage(page);
    items.push(...response.items);
    if (!response.items.length || items.length >= response.total) return items;
  }
}
async function openPublish() {
  form.value = emptyForm(); formError.value = ''; dialog.value = true; busy.value = true;
  try { [classes.value,libraries.value] = await Promise.all([all(examApi.classes),all(examApi.libraries)]); }
  catch (e) { formError.value = (e as Error).message; }
  finally { busy.value = false; }
}
async function publish() {
  if (busy.value) return;
  const f = form.value;
  if (Date.parse(f.closesAt) <= Math.max(Date.parse(f.opensAt), Date.now())) {
    formError.value = '截止时间须晚于开放时间和当前时间。'; return;
  }
  busy.value = true; formError.value = '';
  try {
    await examApi.publish({ ...f, title:f.title.trim(), durationMinutes:f.mode==='INDIVIDUAL' ? f.durationMinutes : null,
      opensAt:new Date(f.opensAt).toISOString(), closesAt:new Date(f.closesAt).toISOString() });
    dialog.value = false; ElMessage.success('考试已发布'); await load();
  } catch (e) { formError.value = (e as Error).message; }
  finally { busy.value = false; }
}
async function enter(row: Exam) {
  if (entering.value) return;
  entering.value = row.id;
  try {
    const current = await examApi.start(row.id);
    if (current.status !== 'ACTIVE') { await load(); return; }
    const paper = await api.assignment(row.id);
    if (!paper.problems.length) throw new Error('本场考试没有可作答的题目');
    await router.push({name:'exam-workspace',params:{assignmentId:row.id,problemId:paper.problems[0].id}});
  } catch (e) { ElMessage.error((e as Error).message); await load(true); }
  finally { entering.value = ''; }
}
const selected = ref<Exam>();
const results = ref<ExamGrade[]>([]), page = ref(1), total = ref(0), resultsError = ref(''), reading = ref(false);
let gradeRequest = 0;
async function grades(row: Exam, next = 1) {
  const serial = ++gradeRequest;
  selected.value = row; reading.value = true; resultsError.value = ''; page.value = next;
  try {
    const response = await examApi.results(row.id,next);
    if (serial === gradeRequest) { results.value = response.items; total.value = response.total; }
  } catch (e) { if (serial === gradeRequest) resultsError.value = (e as Error).message; }
  finally { if (serial === gradeRequest) reading.value = false; }
}
onMounted(() => {
  if (isMock) return;
  void load();
  refreshTimer = setInterval(() => { if (!document.hidden) void load(true); },15000);
});
onBeforeUnmount(() => { ++listing; ++gradeRequest; clearInterval(refreshTimer); });
</script>

<template>
  <div class="page">
    <div class="page-heading"><h1>{{ manager ? '考试管理' : '我的考试' }}</h1>
      <div v-if="!isMock"><el-button @click="load()">刷新</el-button><el-button v-if="manager" type="primary" @click="openPublish">发布考试</el-button></div>
    </div>
    <div v-if="isMock" class="panel">请登录正式课堂使用考试功能。</div>
    <AsyncState v-else :loading="loading" :error="error" :empty="!exams.length" empty-text="暂无考试。" @retry="load()">
      <div class="panel table-panel"><el-table :data="exams">
        <el-table-column prop="title" label="考试名称" min-width="160"/>
        <el-table-column prop="className" label="班级" min-width="100"/>
        <el-table-column label="方式" min-width="125"><template #default="{row}">{{ row.mode === 'UNIFIED' ? '统一考试' : '个人限时 · '+row.durationMinutes+' 分钟' }}</template></el-table-column>
        <el-table-column label="考试窗口" min-width="162"><template #default="{row}">{{ assignmentTime(row.opensAt) }}<br>至 {{ assignmentTime(row.closesAt) }}</template></el-table-column>
        <el-table-column label="状态" min-width="85"><template #default="{row}">{{ statusNames[row.status as ExamStatus] }}</template></el-table-column>
        <el-table-column v-if="!manager" label="得分" width="85"><template #default="{row}">{{ row.grading ? '评测中' : row.score ?? '—' }}</template></el-table-column>
        <el-table-column label="操作" width="115"><template #default="{row}">
          <el-button v-if="manager" link type="primary" @click="grades(row)">查看成绩</el-button>
          <el-button v-else-if="['AVAILABLE','ACTIVE'].includes(row.status)" type="primary" :disabled="!!entering" @click="enter(row)">{{ row.status==='ACTIVE' ? '继续考试' : '开始考试' }}</el-button>
        </template></el-table-column>
      </el-table></div>
    </AsyncState>
    <section v-if="manager && selected" class="panel scores">
      <div class="section-bar"><h2>{{ selected.title }} · 考试成绩</h2><el-button link @click="grades(selected,page)">刷新成绩</el-button></div>
      <AsyncState :loading="reading" :error="resultsError" :empty="!results.length" empty-text="该班暂无学生。" @retry="grades(selected!,page)">
        <el-table :data="results"><el-table-column prop="name" label="学生"/><el-table-column label="参试状态"><template #default="{row}">{{ statusNames[row.status as ExamStatus] }}</template></el-table-column><el-table-column label="通过题数"><template #default="{row}">{{row.completedCount}} / {{row.totalCount}}</template></el-table-column>
          <el-table-column label="得分"><template #default="{row}">{{ row.grading ? '评测中' : row.score+' / '+row.maxScore }}</template></el-table-column></el-table>
        <el-pagination v-if="total>50" :current-page="page" :page-size="50" :total="total" layout="prev, pager, next" @current-change="grades(selected!,$event)" />
      </AsyncState>
    </section>
    <el-dialog v-model="dialog" title="发布考试" width="min(520px, 94vw)" :close-on-click-modal="false">
      <form id="exam-publish" @submit.prevent="publish"><fieldset :disabled="busy">
        <label>考试名称<input v-model="form.title" required maxlength="200"></label>
        <label>班级<select v-model="form.classId" required><option value="">选择班级</option><option v-for="c in classes" :key="c.id" :value="c.id">{{ c.name }}</option></select></label>
        <label>试题来源<select v-model="form.libraryId" required><option value="">选择题库</option><option v-for="l in libraries" :key="l.id" :value="l.id" :disabled="!l.problemCount">{{ l.title }}（{{ l.problemCount }} 题）</option></select></label>
        <label>考试方式<select v-model="form.mode"><option value="UNIFIED">统一开考与截止</option><option value="INDIVIDUAL">个人倒计时</option></select></label>
        <label v-if="form.mode==='INDIVIDUAL'">个人时长（分钟）<input v-model.number="form.durationMinutes" type="number" min="1" max="10080" required></label>
        <label>开放时间<input v-model="form.opensAt" type="datetime-local" required></label>
        <label>截止时间<input v-model="form.closesAt" type="datetime-local" required></label>
        <p>{{ form.mode==='INDIVIDUAL' ? '个人时长从首次开始考试算起，最晚到统一截止时间。' : '所有考生在同一时间截止。' }} 考试关闭 AI 辅助和聊天室，按每题已提交评测的最高分计分。</p>
      </fieldset><p v-if="formError" role="alert">{{ formError }}</p></form>
      <template #footer><el-button @click="dialog=false">取消</el-button><el-button type="primary" native-type="submit" form="exam-publish" :loading="busy">发布考试</el-button></template>
    </el-dialog>
  </div>
</template>
<style scoped>
.scores { margin-top: 24px; }
fieldset { display:grid; gap:12px; border:0; margin:0; padding:0; }
label { display:grid; gap:5px; }
input, select { background:var(--surface); color:var(--text-primary); border:1px solid var(--border); border-radius:4px; padding:8px; width:100%; }
p { color:var(--text-secondary); } [role=alert] { color:var(--el-color-danger); }
</style>
