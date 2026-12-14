<script setup lang="ts">
import { newClientId } from '../lib/id';
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { api, isMock } from '../api';
import { chapterApi, type PracticeStatus, type QuestionChapter } from '../api/chapters';
import { practiceSession } from '../lib/practiceSession';
import type { Assignment, Problem, Submission } from '../api/types';
import { actor, profile } from '../auth';
import { analyseWorkspace, clearWorkspaceAi, workspaceAi } from '../aiWorkspace';
import { readDraft, saveDraft } from '../lib/drafts';
import { poll } from '../lib/poll';
import { dateTime, label } from '../lib/format';
import { initialCode, languageLabel, problemLanguage } from '../lib/problemCode';
import ProblemSheet from '../components/ProblemSheet.vue';
import CodeEditor from '../components/CodeEditor.vue';
import AsyncState from '../components/AsyncState.vue';
import ExamClock from '../components/ExamClock.vue';
import ProblemNavigation from '../components/ProblemNavigation.vue';
import TrialPanel from '../components/TrialPanel.vue';
import ProblemChat from '../components/ProblemChat.vue';
const route = useRoute(); const router = useRouter(); const assignmentId = String(route.params.assignmentId); const problemId = String(route.params.problemId);
const examPage = route.name === 'exam-workspace';
const historyError = ref('');
const assignment = ref<Assignment>(); const navigationError = ref(''); const switchingProblem = ref(false);
const problem = ref<Problem>(); const loading = ref(true); const error = ref(''); const code = ref(''); const saveLabel = ref(''); const history = ref<Submission[]>([]);
const result = ref<Submission>(); const panel = ref('result'); const submitting = ref(false); const judgeError = ref('');
const submittedCode = ref(''); const selectedHistory = ref<Submission>(); const historyOpen = ref(false);
const practice = ref<PracticeStatus>();
const questionChapter = ref<QuestionChapter>();
async function loadQuestionChapter(p: Problem) {
  if (isMock || actor.value?.role !== 'STUDENT') return;
  try {
    const value = await chapterApi.questionChapter(assignmentId, problemId, p.versionId);
    if (!destroyed) questionChapter.value = value;
  } catch { if (!destroyed && !practice.value) practiceError.value = '章节信息暂时无法同步'; }
}
const practiceError = ref('');
const confirmHelp = ref(false);
let session: ReturnType<typeof practiceSession> | undefined;
let pulseTimer: ReturnType<typeof setInterval> | undefined;
function syncFocus() { void session?.setActive(document.visibilityState === 'visible' && document.hasFocus()); }
function pausePractice() { void session?.setActive(false); }
function startPractice(p: Problem) {
  if (examPage || session || isMock || actor.value?.role !== 'STUDENT') return;
  const owner = actor.value.id;
  const context = { assignmentId, problemId, problemVersionId: p.versionId, tabId: newClientId() };
  session = practiceSession(
    event => {
      if (actor.value?.id !== owner) return Promise.reject(new Error('登录状态已改变'));
      return chapterApi.pulse(context, event);
    },
    value => { practice.value = value; practiceError.value = ''; },
    () => { if (practice.value) practice.value.helpAvailable = false; practiceError.value = '练习进度同步失败'; },
  );
  syncFocus();
  pulseTimer = setInterval(() => { if (document.visibilityState === 'visible' && document.hasFocus()) void session?.tick(); }, 10000);
}
function editCode(value: string) { code.value = value; void session?.edit(); }
function rearmPractice() {
  session?.armEdit();
  if (code.value !== submittedCode.value) void session?.edit();
}
let analysedCode = '';
clearWorkspaceAi();
workspaceAi.active = true;
workspaceAi.style = profile.value?.aiReplyStyle || 'GUIDED';
api.aiProvider().then(value => { if(!destroyed) workspaceAi.provider=value.providerMode; }).catch(()=>{});
watch(profile,value=>{if(!workspaceAi.analysis&&!workspaceAi.busy)workspaceAi.style=value?.aiReplyStyle||'GUIDED';});
const language = computed(() => problemLanguage(problem.value));
const isFunction = computed(() => problem.value?.problemType === 'FUNCTION');
const problemNumber = computed(() => {
  const index = assignment.value?.problems.findIndex(p => p.id === problemId) ?? -1;
  return index < 0 ? undefined : index + 1;
});
const sourceFile = computed(() => `${isFunction.value ? 'solution' : 'main'}.${language.value === 'CPP17' ? 'cpp' : 'c'}`);
const byteCount = computed(() => new TextEncoder().encode(code.value).length);
let judgeAbort = new AbortController(); let saveTimer: ReturnType<typeof setTimeout> | undefined;
let requestKey = ''; let requestCode = ''; let destroyed = false;
let navigationTimer: ReturnType<typeof setTimeout> | undefined; let navigationRequest = 0;
async function load() { loading.value = true; error.value = ''; try { const p = await api.problem(assignmentId, problemId); if (destroyed) return; problem.value = p; workspaceAi.problemTitle=p.title; code.value = initialCode(p, readDraft(actor.value!.id, assignmentId, p.versionId)); startPractice(p); await Promise.all([loadHistory(), loadQuestionChapter(p)]); } catch (e) { error.value = (e as Error).message; } finally { loading.value = false; } }
async function loadNavigation() {
  if (destroyed) return;
  clearTimeout(navigationTimer);
  const request = ++navigationRequest;
  navigationError.value = '';
  try {
    const value = await api.assignment(assignmentId);
    if (destroyed || request !== navigationRequest) return;
    if (!!value.exam !== examPage) {
      await router.replace({ name:value.exam ? 'exam-workspace' : 'workspace', params:{assignmentId,problemId} }); return;
    }
    assignment.value = value; workspaceAi.enabled=value.aiEnabled!==false; workspaceAi.ready=true; workspaceAi.contextError='';
    navigationTimer = setTimeout(refreshNavigation, value.problems.some(p => p.progress?.pending || !p.progress) ? 1500 : 15000);
  } catch (e) { if (!destroyed && request === navigationRequest) { navigationError.value = (e as Error).message; if(!workspaceAi.ready)workspaceAi.contextError=navigationError.value; navigationTimer = setTimeout(refreshNavigation, 15000); } }
}
function refreshNavigation() {
  if (destroyed) return;
  if (document.visibilityState !== 'hidden') void loadNavigation();
  else navigationTimer = setTimeout(refreshNavigation, 15000);
}
onMounted(() => {
  window.addEventListener('focus', refreshNavigation);
  document.addEventListener('visibilitychange', refreshNavigation);
  window.addEventListener('focus', syncFocus);
  window.addEventListener('blur', pausePractice);
  window.addEventListener('pagehide', pausePractice);
  window.addEventListener('pageshow', syncFocus);
  document.addEventListener('visibilitychange', syncFocus);
});
async function goToProblem(targetId: string) {
  if (switchingProblem.value || !problem.value || !actor.value || targetId === problemId || !assignment.value?.problems.some(p => p.id === targetId)) return;
  clearTimeout(saveTimer);
  if (!saveDraft(actor.value.id, assignmentId, problem.value.versionId, code.value)) {
    saveLabel.value = '草稿保存失败，请复制备份';
    ElMessage.error('草稿保存失败，请先复制代码备份后再切题。');
    return;
  }
  switchingProblem.value = true;
  try { await router.push({name:examPage ? 'exam-workspace' : 'workspace',params:{assignmentId,problemId:targetId}}); }
  catch { ElMessage.error('切换题目失败，请重试。'); }
  finally { switchingProblem.value = false; }
}
async function loadHistory() { historyError.value = ''; try { const rows = await api.submissions(assignmentId, problemId); if (!destroyed) history.value = rows.items; } catch (e) { if (!destroyed) historyError.value = (e as Error).message; } }
watch(code, value => { workspaceAi.codeChanged=!!analysedCode&&value!==analysedCode; clearTimeout(saveTimer); saveLabel.value = '正在保存…'; saveTimer = setTimeout(() => { if (problem.value && actor.value) saveLabel.value = saveDraft(actor.value.id, assignmentId, problem.value.versionId, value) ? '已保存至当前标签页' : '草稿保存失败，请复制备份'; }, 400); });
function input() { if (!problem.value || !code.value.trim()) throw new Error('请先编写代码。'); if (byteCount.value > problem.value.codeLimitBytes) throw new Error('代码超过题目长度限制。'); return { assignmentId, problemId, problemVersionId: problem.value.versionId, sourceCode: code.value }; }
async function analyse(directHelp = false) {
  confirmHelp.value = false;
  if (workspaceAi.busy || !workspaceAi.ready || !workspaceAi.enabled || (directHelp && !practice.value?.helpAvailable)) return;
  try {
    const data = input();
    analysedCode = data.sourceCode;
    await analyseWorkspace(assignmentId, problem.value!, data.sourceCode, profile.value?.aiReplyStyle || 'GUIDED', directHelp);
    if (!destroyed) void session?.tick();
  } catch (error) { workspaceAi.error = (error as Error).message; }
}
async function watchResult(id: string) {
  judgeAbort.abort();
  judgeAbort = new AbortController();
  const judged = await poll(() => api.submission(id), r => ['FINISHED', 'SYSTEM_ERROR'].includes(r.status),
    r => { result.value = r; }, judgeAbort.signal, isMock ? 350 : 1200);
  if (judged.verdict === 'ACCEPTED') rearmPractice();
  await Promise.all([loadHistory(), loadNavigation()]);
}
async function submit() {
  judgeError.value = '';
  submitting.value = true;
  panel.value = 'result';
  try {
    const data = input();
    if (requestCode !== data.sourceCode || !requestKey) { requestCode = data.sourceCode; requestKey = newClientId(); }
    submittedCode.value = data.sourceCode;
    await session?.flushed();
    if (destroyed) return;
    const queued = await api.submit({ ...data, language: language.value }, requestKey);
    if (destroyed) return;
    rearmPractice();
    result.value = { ...queued, verdict: null, score: null, maxScore: problem.value!.maxScore, compileMessage: '', caseResults: [] };
    void loadNavigation();
    await watchResult(queued.id);
    requestKey = '';
  } catch (e) { if ((e as Error).name !== 'AbortError') judgeError.value = (e as Error).message; }
  finally { submitting.value = false; }
}
async function retryResult() { if (!result.value) return; submitting.value = true; judgeError.value = ''; try { await watchResult(result.value.id); } catch (e) { if ((e as Error).name !== 'AbortError') judgeError.value = (e as Error).message; } finally { submitting.value = false; } }
async function inspectHistory(row: Submission) { try { selectedHistory.value = await api.submission(row.id); historyOpen.value = true; } catch (e) { ElMessage.error((e as Error).message); } }
onMounted(load); onMounted(loadNavigation); onBeforeUnmount(() => { destroyed = true;
  void session?.close();
  clearInterval(pulseTimer);
  window.removeEventListener('focus', syncFocus);
  window.removeEventListener('blur', pausePractice);
  window.removeEventListener('pagehide', pausePractice);
  window.removeEventListener('pageshow', syncFocus);
  document.removeEventListener('visibilitychange', syncFocus);
  clearWorkspaceAi(); clearTimeout(navigationTimer); window.removeEventListener('focus', refreshNavigation); document.removeEventListener('visibilitychange', refreshNavigation); judgeAbort.abort(); clearTimeout(saveTimer); if (problem.value && actor.value) saveDraft(actor.value.id, assignmentId, problem.value.versionId, code.value); });
</script>
<template><div class="workspace page"><ExamClock v-if="examPage" :assignment-id="assignmentId"/><el-dialog v-model="confirmHelp" title="使用「帮帮我！」" width="420px">
<p>你会收到更直接的指导。获得帮助后，本题计入章节掌握度的分数会降低。正式评测仍按测试点计分。</p>
<template #footer><el-button @click="confirmHelp = false">继续独立作答</el-button><el-button type="primary" @click="analyse(true)">确认获取帮助</el-button></template>
</el-dialog><div v-if="!assignment" class="workspace-heading"><RouterLink :to="examPage ? '/exams' : '/'" class="back-link">← {{ examPage ? '返回考试' : '返回作业' }}</RouterLink><span class="muted">在线编程 · {{ languageLabel(language) }}{{ isFunction ? ' · 函数题' : '' }}</span></div><ProblemNavigation v-if="assignment" :assignment="assignment" :current-id="problemId" :busy="loading || switchingProblem" @navigate="goToProblem" /><div v-if="navigationError" class="navigation-error"><el-alert title="目录或完成状态更新失败，当前题目仍可作答。" type="warning" :closable="false" /><el-button link @click="loadNavigation">重新加载题目导航</el-button></div><AsyncState :loading="loading" :error="error" @retry="load"><div v-if="problem" class="workspace-grid" :class="{'with-chat': assignment?.chatEnabled}"><div class="statement-column"><ProblemSheet :problem="problem" :number="problemNumber" :practice="practice ?? questionChapter" /><section v-if="!isMock" class="manual-test-panel panel" aria-labelledby="manual-test-title"><h2 id="manual-test-title">手动验证</h2><TrialPanel :key="problem.versionId" :problem="problem" :assignment-id="assignmentId" :code="code"/></section></div><section class="coding-column"><div class="editor-panel panel"><div class="editor-toolbar"><strong><span class="file-dot"></span>{{ sourceFile }}</strong><span>{{ languageLabel(language) }} <span class="separator">·</span> {{ language === 'CPP17' ? 'G++' : 'GCC' }}</span></div><CodeEditor :model-value="code" :language="language" @update:model-value="editCode" /><div class="editor-status"><span>{{ practiceError || saveLabel }}</span><span :class="{ danger: byteCount > problem.codeLimitBytes }">{{ byteCount }} / {{ problem.codeLimitBytes }} 字节</span></div><p v-if="workspaceAi.enabled" class="ai-provider-note"><template v-if="workspaceAi.provider==='DEEPSEEK'">AI 服务：DeepSeek · </template>分析时将发送当前代码、题目信息<template v-if="workspaceAi.style==='TINO'">及称呼</template>。</p><div class="editor-actions"><el-button v-if="workspaceAi.enabled" :loading="workspaceAi.busy" :disabled="!code.trim() || byteCount > problem.codeLimitBytes" @click="analyse()">AI 排错</el-button><el-button v-if="workspaceAi.enabled && practice?.helpAvailable" :disabled="workspaceAi.busy || !code.trim() || byteCount > problem.codeLimitBytes" @click="confirmHelp = true">帮帮我！</el-button><el-button type="primary" :loading="submitting" :disabled="!code.trim() || byteCount > problem.codeLimitBytes" @click="submit">提交评测</el-button></div></div><div class="feedback-panel panel"><el-tabs v-model="panel"><el-tab-pane label="评测结果" name="result"><p v-if="isMock && result" class="demo-inline">固定演示结果，与当前代码正确性无关。</p><el-alert v-if="judgeError" :title="judgeError" type="error" :closable="false" /><el-button v-if="judgeError && result" class="mt" @click="retryResult" :loading="submitting">重新查询结果</el-button><div v-if="result" :key="`${result.id}:${result.status}:${result.verdict}`" class="result-reveal" :class="{ 'judge-pending': result.status !== 'FINISHED' && result.status !== 'SYSTEM_ERROR' }"><div class="result-heading"><el-tag :type="result.verdict === 'ACCEPTED' ? 'success' : result.status === 'SYSTEM_ERROR' ? 'danger' : 'warning'">{{ label(result.verdict || result.status) }}</el-tag><strong>{{ result.score === null ? '—' : result.score }}<small> / {{ result.maxScore }} 分</small></strong></div><p v-if="code !== submittedCode" class="muted">此结果对应先前提交的代码，编辑后的代码尚未评测。</p><p v-if="result.status === 'SYSTEM_ERROR'" role="alert">评测服务暂不可用，本次不判定为答案错误。</p><p v-if="result.caseResults.some(c => c.status === 'PRESENTATION_ERROR')" class="format-feedback" role="status">部分测试点的输出内容一致，但格式不符。请检查空格、换行和多余空行；仅缺少最后一个换行符不影响通过。</p><pre v-if="result.compileMessage" class="diagnostic">{{ result.compileMessage }}</pre><el-table v-if="result.caseResults.length" :data="result.caseResults" size="small"><el-table-column prop="caseIndex" label="测试点" width="75" /><el-table-column label="结果"><template #default="{ row }"><span :class="row.status === 'ACCEPTED' ? 'success' : 'warning'">{{ label(row.status) }}</span></template></el-table-column><el-table-column label="耗时" width="75"><template #default="{ row }">{{ row.timeMs }} ms</template></el-table-column><el-table-column label="内存" width="95"><template #default="{ row }">{{ row.memoryKb }} KiB</template></el-table-column><el-table-column prop="score" label="得分" width="65" /></el-table></div><div v-else-if="!judgeError" class="feedback-empty"><span>⌁</span><p>{{ isFunction ? '完成函数，提交后查看评测结果' : '编写程序，提交后查看评测结果' }}</p></div></el-tab-pane><el-tab-pane :label="`提交记录 (${history.length})`" name="history"><el-alert v-if="historyError" :title="historyError" type="error" :closable="false" /><el-button v-if="historyError" @click="loadHistory">重新加载记录</el-button><el-empty v-if="!history.length" description="还没有提交记录" :image-size="50" /><el-table v-else :data="history" size="small"><el-table-column label="时间"><template #default="{ row }">{{ row.submittedAt ? dateTime(row.submittedAt) : '—' }}</template></el-table-column><el-table-column label="结果"><template #default="{ row }">{{ label(row.verdict || row.status) }}</template></el-table-column><el-table-column label="得分" width="60"><template #default="{ row }">{{ row.score ?? '—' }}</template></el-table-column><el-table-column width="80"><template #default="{ row }"><el-button link type="primary" @click="inspectHistory(row)">查看代码</el-button></template></el-table-column></el-table></el-tab-pane></el-tabs></div></section><ProblemChat v-if="assignment?.chatEnabled" :assignment-id="assignmentId" :problem-id="problemId" :enabled="true"/></div></AsyncState><el-dialog v-model="historyOpen" title="历史提交 · 只读" width="700px"><pre class="diagnostic">{{ selectedHistory?.sourceCode ?? '暂无可查看的代码。' }}</pre></el-dialog></div></template>

<style scoped>
.workspace { max-width: 1800px; padding: 20px 28px 40px; }
.workspace-grid { display: grid; grid-template-columns: minmax(260px, .92fr) minmax(380px, 1.15fr); gap: 28px; align-items: start; }
.statement-column { display: grid; gap: 24px; min-width: 0; align-content: start; }
.manual-test-panel { min-width: 0; padding: 18px; box-shadow: none; }
.manual-test-panel h2 { margin-bottom: 12px; }
.coding-column { position: sticky; top: calc(var(--mast-height) + 12px); max-height: calc(100dvh - var(--mast-height) - 24px); display: grid; grid-template-columns: minmax(0, 1fr); grid-template-rows: auto minmax(0, 1fr); gap: 12px; min-width: 0; }
.editor-panel { padding: 0; border-radius: 3px; box-shadow: none; border: 1px solid var(--border); }
.editor-toolbar { display: flex; align-items: stretch; padding: 0 14px 0 0; background: #282f52; color: #d9def6; font: 12px/1.5 Consolas,monospace; }
.editor-toolbar strong { display: flex; align-items: center; gap: 8px; padding: 8px 14px; background: #343e67; color: #f2f2ff; border-top: 2px solid #a6a2ff; font-weight: 500; }
.editor-toolbar > span { align-self: center; }
.file-dot { width: 6px; height: 6px; border-radius: 50%; background: #b1b8ff; }
.editor-panel :deep(.code-editor) { height: clamp(220px, 44dvh, 470px); }
.editor-status { padding: 7px 14px; font-size: 12px; background: var(--surface); border-top: 1px solid var(--border-subtle); gap: 10px; }
.ai-provider-note { margin: 0; padding: 8px 14px; color: var(--text-muted); font-size: 12px; line-height: 1.6; }
.editor-actions { flex-wrap: wrap; padding: 12px 14px; background: var(--surface-soft); border-top: 1px solid var(--border-subtle); gap: 8px; }
.coding-column .feedback-panel { min-width: 0; padding: 0 16px 14px; overflow: auto; min-height: 120px; box-shadow: none; border-radius: 6px; }
.feedback-empty { padding: 16px 0; }
.feedback-empty > span { display: none; }
.feedback-empty p { font-size: 12px; }
:deep(.el-tabs__item) { font-size: 13px; height: 44px; }
.format-feedback { margin: 12px 0; padding: 12px 14px; border-left: 3px solid var(--warning-border); background: var(--warning-soft); color: var(--warning-text); line-height: 1.7; }
.judge-pending { position: relative; padding-bottom: 5px; overflow: hidden; }
.judge-pending::after { content: ''; position: absolute; inset: auto auto 0 0; width: 36%; height: 2px; background: var(--action-gradient); }
@media (prefers-reduced-motion: no-preference) {
  .result-reveal:not(.judge-pending) { animation: feedback-arrive .4s cubic-bezier(.22,1,.36,1); }
  .judge-pending::after { animation: judge-progress 1.25s ease-in-out infinite alternate; }
  @keyframes judge-progress { to { transform: translateX(177%); } }
}
:deep(.editor-actions .el-button) { transition: background-color .2s, transform .15s; }
:deep(.editor-actions .el-button:active:not(:disabled)) { transform: scale(.98); }
.workspace-grid.with-chat { grid-template-columns: minmax(230px, .85fr) minmax(360px, 1.2fr) minmax(240px, .8fr); gap: 20px; }
@media (max-width: 1400px) {
  .workspace-grid.with-chat { grid-template-columns: minmax(260px, .92fr) minmax(380px, 1.15fr); gap: 28px; }
  .workspace-grid.with-chat > .chat-panel { grid-column: 1 / -1; position: static; }
}
@media (max-width: 1100px) {
  .workspace { padding: 14px 16px 32px; }
  .workspace-grid, .workspace-grid.with-chat { grid-template-columns: minmax(240px, .96fr) minmax(330px, 1.04fr); gap: 16px; }
  .editor-panel :deep(.code-editor) { height: clamp(200px, 42dvh, 430px); }
}
@media (max-width: 860px) {
  .workspace-grid, .workspace-grid.with-chat { grid-template-columns: minmax(0, 1fr); }
  .coding-column { position: static; max-height: none; grid-template-rows: auto auto; }
  .coding-column .feedback-panel { overflow: visible; }
  .editor-panel :deep(.code-editor) { height: 320px; }
}
@media (max-width: 600px) {
  .workspace { padding: 14px; }
  .editor-status { font-size: 11px; }
  .editor-actions { justify-content: flex-end; }
  .editor-actions :deep(.el-button + .el-button) { margin-left: 0; }
}
@media (min-width: 861px) and (max-height: 650px) {
  .editor-panel :deep(.code-editor) { height: 160px; }
  .coding-column .feedback-panel { min-height: 80px; }
}
@keyframes feedback-arrive { from { opacity: 0; transform: translateY(12px); } to { opacity: 1; transform: translateY(0); } }
@media (prefers-reduced-motion: reduce) { *, :deep(*) { animation: none !important; transition: none !important; } }
</style>
