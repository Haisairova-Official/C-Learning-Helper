<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { chapterApi, type Chapter, type ScoringPolicy, type ScoringPreset } from '../api/chapters';
import { isMock } from '../api';
import AsyncState from '../components/AsyncState.vue';

const form = ref<ScoringPolicy>();
const loading = ref(false);
const saving = ref(false);
const error = ref('');
const saveError = ref('');
const recencyMode = ref<'POWER' | 'CUSTOM'>('POWER');
const customWeights = ref<number[]>([]);
let savedPower = 1;
const weightError = computed(() => {
  if (recencyMode.value !== 'CUSTOM') return '';
  const values = customWeights.value;
  if (values.length !== 20) return '请填写 20 个权重。';
  for (let i = 0; i < values.length; i++) {
    if (!Number.isFinite(values[i]) || values[i] <= 0 || values[i] > 1000000) return `第 ${i + 1} 题的权重须大于 0 且不超过 1000000。`;
    if (i && values[i] <= values[i - 1]) return `第 ${i + 1} 题的权重须大于第 ${i} 题。`;
  }
  return '';
});
function changeMode(event: Event) {
  recencyMode.value = (event.target as HTMLSelectElement).value === 'CUSTOM' ? 'CUSTOM' : 'POWER';
  if (recencyMode.value === 'CUSTOM' && form.value && !(form.value.recencyPower > 0 && form.value.recencyPower <= 8)) {
    form.value.recencyPower = savedPower;
  }
}
const sum = computed(() => form.value ? Number(form.value.resultWeight) + Number(form.value.speedWeight) + Number(form.value.guidanceWeight) : 0);
const weights = [
  { key: 'resultWeight', title: '评测结果' },
  { key: 'speedWeight', title: '编写速度' },
  { key: 'guidanceWeight', title: '普通 AI 指导使用情况' },
] as const;
const chapters = ref<Chapter[]>([]);
const chapterId = ref('');
const presets = ref<ScoringPreset[]>([]);
const presetId = ref('');
const presetName = ref('');
const presetError = ref('');
const naming = ref(false);
const policyLoading = ref(false);
const policyError = ref('');
const original = ref('');
const formElement = ref<HTMLFormElement>();
let request = 0;
function showPolicy(value: ScoringPolicy) {
  form.value = { ...value };
  savedPower = value.recencyPower;
  recencyMode.value = value.recencyWeights ? 'CUSTOM' : 'POWER';
  customWeights.value = value.recencyWeights?.slice() ?? Array.from({ length: 20 }, (_, i) => i + 1);
}
function draft() {
  return { ...form.value!, recencyWeights: recencyMode.value === 'CUSTOM' ? [...customWeights.value] : null };
}
async function selectChapter(id: string) {
  const token = ++request;
  chapterId.value = id;
  form.value = undefined;
  presetId.value = ''; saveError.value = ''; presetError.value = ''; policyError.value = ''; naming.value = false;
  if (!id) return;
  policyLoading.value = true;
  try {
    const value = await chapterApi.policy(id);
    if (token !== request) return;
    showPolicy(value);
    original.value = JSON.stringify(draft());
  } catch (e) { if (token === request) policyError.value = (e as Error).message; }
  finally { if (token === request) policyLoading.value = false; }
}
async function changeChapter(event: Event) {
  const select = event.target as HTMLSelectElement;
  const next = select.value;
  select.value = chapterId.value;
  if (form.value && original.value !== JSON.stringify(draft())) {
    try { await ElMessageBox.confirm('本章有尚未保存的评分设置，仍要切换章节吗？','切换章节'); }
    catch { return; }
  }
  await selectChapter(next);
}
async function load() {
  loading.value = true; error.value = '';
  try {
    [chapters.value,presets.value] = await Promise.all([chapterApi.teacherChapters(),chapterApi.presets()]);
    await selectChapter(chapters.value[0]?.id ?? '');
  } catch (e) { error.value = (e as Error).message; }
  finally { loading.value = false; }
}
function applyPreset() {
  const selected = presets.value.find(p => p.id === presetId.value);
  if (selected) { showPolicy(selected.policy); ElMessage.success(`已加载「${selected.name}」，保存后对本章生效`); }
}
async function save(asPreset = false) {
  if (!form.value || !chapterId.value || sum.value !== 100 || weightError.value || saving.value || !formElement.value?.reportValidity()) return;
  if (asPreset && !presetName.value.trim()) return;
  saving.value = true; saveError.value = ''; presetError.value = '';
  try {
    const value = draft();
    if (asPreset) {
      const item = await chapterApi.createPreset(presetName.value.trim(),value);
      presets.value = [...presets.value,item]; presetId.value = item.id; naming.value = false;
      ElMessage.success('预设已保存');
    } else {
      await chapterApi.savePolicy(chapterId.value,value);
      original.value = JSON.stringify(value); savedPower = value.recencyPower;
      ElMessage.success('本章评分设置已保存');
    }
  } catch (e) {
    if (asPreset) presetError.value = (e as Error).message;
    else saveError.value = (e as Error).message;
  }
  finally { saving.value = false; }
}
onMounted(() => { if (!isMock) void load(); });
</script>

<template>
  <div class="page">
    <div class="page-heading"><h1>掌握度评分设置</h1></div>
    <p v-if="isMock" class="panel">请登录正式课堂管理评分设置。</p>
    <AsyncState v-else :loading="loading" :error="error" @retry="load">
      <div v-if="chapters.length" class="panel policy scope">
        <label>评分章节<select aria-label="评分章节" :value="chapterId" :disabled="saving" @change="changeChapter">
          <option v-for="ch in chapters" :key="ch.id" :value="ch.id">{{ ch.title }}</option>
        </select></label>
        <div v-if="form" class="preset-row">
          <label>评分预设<select v-model="presetId" :disabled="saving || !presets.length">
            <option value="">{{ presets.length ? '选择预设' : '暂无已保存的预设' }}</option>
            <option v-for="p in presets" :key="p.id" :value="p.id">{{ p.name }}</option>
          </select></label>
          <el-button :disabled="!presetId || saving" @click="applyPreset">加载预设</el-button>
          <el-button :disabled="saving" :aria-expanded="naming" @click="naming = !naming; presetName = ''; presetError = ''">另存为预设</el-button>
        </div>
        <div v-if="form && naming" class="preset-row">
          <label>预设名称<input v-model="presetName" maxlength="100" :disabled="saving" @keydown.enter.prevent="save(true)"></label>
          <el-button :disabled="!presetName.trim() || saving" @click="save(true)">保存预设</el-button>
        </div>
        <el-alert v-if="naming && presetError" :title="presetError" type="error" :closable="false" />
      </div>
      <el-empty v-else description="创建章节后即可设置掌握度评分。"><RouterLink to="/teacher/chapters">前往章节管理</RouterLink></el-empty>
      <AsyncState v-if="chapterId" :loading="policyLoading" :error="policyError" @retry="selectChapter(chapterId)">
      <form v-if="form" ref="formElement" class="panel policy" @submit.prevent="save()">
        <fieldset :disabled="saving"><legend>作答计时</legend>
          <label>开始计时<select v-model="form.timingStart"><option value="OPEN">打开题目</option><option value="EDIT">首次编辑代码</option></select></label>
          <label>结束计时<select v-model="form.timingEnd"><option value="SUBMIT">正式提交</option><option value="ACCEPTED">评测全部通过</option></select></label>
          <label>用时口径<select v-model="form.timingMode"><option value="ACTIVE">仅计当前作答页活跃时长</option><option value="ELAPSED">计开始至结束的经过时间</option></select></label>
          <label>多次进入同题<select v-model="form.crossSession"><option value="SUM">累计各次作答</option><option value="LATEST">取最近一次作答</option></select></label>
        </fieldset>
        <fieldset :disabled="saving"><legend>单题内部评分</legend>
          <label v-for="item in weights" :key="item.key">{{ item.title }}权重（%）<input v-model.number="form[item.key]" type="number" min="0" max="100" step="1" required></label>
          <p :class="{ invalid: sum !== 100 }">权重合计 {{ sum }}%，须等于 100%。</p>
          <label>目标作答用时（分钟）<input v-model.number="form.targetMinutes" type="number" min="1" max="10080" step="1" required></label>
          <label>普通指导计分上限（次）<input v-model.number="form.guidanceLimit" type="number" min="1" max="1000" step="1" required></label>
          <label>获得「帮帮我！」后的得分系数<input v-model.number="form.helpMultiplier" type="number" min="0" step="any" required></label>
          <p>系数范围为 0 至小于 1。例如 0.35 表示保留该题内部加权分的 35%。</p>
        </fieldset>
        <fieldset :disabled="saving"><legend>维度掌握度</legend>
          <label>同题重复提交<select v-model="form.repeatPolicy"><option value="LATEST">取最近一次</option><option value="BEST">取最高分记录</option><option value="FIRST">取首次记录</option></select></label>
          <label>近期题目权重方式<select :value="recencyMode" @change="changeMode"><option value="POWER">按指数计算</option><option value="CUSTOM">逐题指定权重</option></select></label>
          <label v-if="recencyMode === 'POWER'">近期题目权重指数<input v-model.number="form.recencyPower" type="number" min="0" max="8" step="any" required></label>
          <template v-if="recencyMode === 'CUSTOM'">
            <p>从最早到最新依次填写 20 个递增的正数。完成 N 题时，取前 N 项按比例加权。</p>
            <div class="order-weights" role="group" aria-label="逐题权重">
              <label v-for="(_, i) in customWeights" :key="i">第 {{ i + 1 }} 题
                <input v-model.number="customWeights[i]" type="number" min="0" max="1000000" step="any" required>
              </label>
            </div>
            <p v-if="weightError" class="invalid" role="alert">{{ weightError }}</p>
          </template>
          <p v-else>最近 20 题按完成先后加权。指数大于 0 且不超过 8，数值越大，近期题目占比越高。</p>
        </fieldset>
        <el-alert v-if="saveError" :title="saveError" type="error" :closable="false" />
        <el-button type="primary" native-type="submit" :disabled="sum !== 100 || form.helpMultiplier >= 1 || form.recencyPower <= 0 || !!weightError" :loading="saving">保存本章设置</el-button>
      </form>
      </AsyncState>
    </AsyncState>
  </div>
</template>

<style scoped>
.scope { margin-bottom: 16px; }
.preset-row { display: flex; flex-wrap: wrap; align-items: end; gap: 8px; margin-top: 12px; }
.preset-row label { flex: 1 1 12rem; min-width: 0; }
.preset-row .el-button + .el-button { margin-left: 0; }
.scope .el-alert { margin: 12px 0 0; }
.policy { max-width: 880px; }
fieldset { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 15px 28px; border: 0; padding: 0 0 24px; margin: 0 0 18px; border-bottom: 1px solid var(--border); }
legend { padding: 0; margin-bottom: 13px; font-weight: 650; font-size: 17px; }
label { display: grid; gap: 5px; font-size: 13px; }
input, select { min-width: 0; width: 100%; color: var(--text-primary); background: var(--surface); border: 1px solid var(--border); border-radius: 4px; padding: 8px 10px; }
.order-weights { grid-column: 1/-1; display: grid; grid-template-columns: repeat(auto-fit,minmax(82px,1fr)); gap: 12px; }
p { grid-column: 1/-1; font-size: 13px; color: var(--text-secondary); margin: 0; }
.invalid { color: var(--el-color-danger); }
.el-alert { margin-bottom: 15px; }
@media(max-width: 640px) { fieldset { grid-template-columns: 1fr; } .preset-row label { flex-basis: 100%; } }
</style>
