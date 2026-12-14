<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessageBox } from 'element-plus';
import { examApi } from '../api/exams';

const props = defineProps<{ assignmentId:string }>();
const router = useRouter();
const seconds = ref<number>(), error = ref(''), busy = ref(false);
let until: number | undefined, disposed = false, refreshing = false;
let timer: ReturnType<typeof setInterval>, sync: ReturnType<typeof setInterval>;
const display = computed(() => seconds.value === undefined ? '—' :
  [Math.floor(seconds.value/3600),Math.floor(seconds.value%3600/60),seconds.value%60].map(n=>String(n).padStart(2,'0')).join(':'));
function tick() {
  if (until === undefined) return;
  seconds.value = Math.max(0,Math.ceil((until-performance.now())/1000));
  if (seconds.value===0) { until=undefined; void refresh(); }
}
async function refresh() {
  if (disposed || refreshing) return;
  refreshing = true;
  try {
    const exam = await examApi.get(props.assignmentId);
    if (disposed) return;
    if (exam.status!=='ACTIVE' || !exam.deadline) { await router.replace('/exams'); return; }
    until = performance.now()+Date.parse(exam.deadline)-Date.parse(exam.serverNow);
    error.value=''; tick();
  } catch (e) { if (!disposed) error.value=(e as Error).message; }
  finally { refreshing=false; }
}
async function finish() {
  if (busy.value) return;
  busy.value=true;
  try {
    try { await ElMessageBox.confirm('仅计入已提交评测的代码。交卷后不能继续作答。','确认交卷',{confirmButtonText:'交卷',cancelButtonText:'继续作答'}); }
    catch { return; }
    await examApi.finish(props.assignmentId);
    if (!disposed) await router.replace('/exams');
  } catch (e) { error.value=(e as Error).message; }
  finally { busy.value=false; }
}
onMounted(() => { void refresh(); timer=setInterval(tick,500); sync=setInterval(refresh,15000); window.addEventListener('focus',refresh); });
onBeforeUnmount(() => { disposed=true; clearInterval(timer); clearInterval(sync); window.removeEventListener('focus',refresh); });
</script>
<template><div class="exam-clock panel"><strong>剩余时间 <time>{{ display }}</time></strong>
  <span>每题以已提交评测的最高分计分</span><small v-if="error" role="alert">{{ error }}</small>
  <el-button type="primary" :loading="busy" @click="finish">交卷</el-button></div></template>
<style scoped>.exam-clock { display:flex; flex-wrap:wrap; align-items:center; gap:16px; margin-bottom:12px; padding:12px 18px; }
time { font-variant-numeric:tabular-nums; }.exam-clock span { font-size:13px;color:var(--text-secondary); }.exam-clock button { margin-left:auto; }</style>
