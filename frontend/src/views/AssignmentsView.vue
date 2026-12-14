<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { ArrowDown, ArrowRight, Search } from '@element-plus/icons-vue';
import { api } from '../api';
import type { Assignment, AssignmentProblem } from '../api/types';
import { assignmentTime } from '../lib/format';
import { progressLabel, progressTone } from '../lib/problemProgress';
import AsyncState from '../components/AsyncState.vue';

const rows = ref<Assignment[]>([]);
const loading = ref(true);
const error = ref('');
const search = ref('');
const selected = ref('');
const now = ref(Date.now());
const visible = computed(() => rows.value.filter(a => a.title.includes(search.value.trim())));
const total = computed(() => rows.value.reduce((n, a) => n + a.problems.length, 0));
const completed = computed(() => rows.value.reduce((n, a) => n + a.completedCount, 0));
const chapters = computed(() => visible.value.map(assignment => ({
  assignment,
  next: assignment.problems.find(p => !p.progress?.pending && p.progress?.status !== 'PENDING' && p.progress?.status !== 'ACCEPTED'),
})));
function state(a: Assignment) {
  if (now.value < Date.parse(a.opensAt)) return '尚未开放';
  if (now.value > Date.parse(a.closesAt)) return '已截止';
  return '进行中';
}
watch(chapters, list => {
  if (list.some(({ assignment }) => assignment.id === selected.value)) return;
  const open = list.filter(({ assignment, next }) => next && state(assignment) === '进行中');
  open.sort((a, b) => Date.parse(a.assignment.closesAt) - Date.parse(b.assignment.closesAt));
  selected.value = (open[0] || list[0])?.assignment.id ?? '';
});
function problemLink(a: Assignment, p: AssignmentProblem) {
  return { name: 'workspace', params: { assignmentId: a.id, problemId: p.id } };
}
async function load() {
  loading.value = true;
  error.value = '';
  try { rows.value = (await api.assignments()).items; }
  catch (e) { error.value = (e as Error).message; }
  finally { loading.value = false; }
}
let clock: ReturnType<typeof setInterval>;
onMounted(() => { void load(); clock = setInterval(() => { now.value = Date.now(); }, 15000); });
onBeforeUnmount(() => clearInterval(clock));
</script>

<template>
  <div class="assignment-book">
    <header class="book-heading">
      <div>
        <h1>我的作业</h1>
        <p v-if="!loading && !error">{{ rows.length }} 份作业<span> / </span>{{ total }} 题中已完成 {{ completed }} 题</p>
      </div>
      <el-input v-model="search" :prefix-icon="Search" placeholder="搜索作业名称" aria-label="搜索作业" clearable class="book-search" />
    </header>
    <AsyncState :loading="loading" :error="error" :empty="!visible.length"
      :empty-text="search.trim() ? '没有找到符合条件的作业。' : '当前没有已发布的作业。'" @retry="load">
      <article v-for="{ assignment: a, next } in chapters" :key="a.id" class="chapter" :class="{ open: selected === a.id }">
        <header class="chapter-head">
          <div v-if="selected === a.id" class="cover-print" aria-hidden="true">
            <div class="cover-rings"><i v-for="i in 9" :key="i" :style="{ '--layer': i - 1 }"></i></div>
          </div>
          <div class="chapter-copy">
            <div class="chapter-meta"><span :class="{ live: state(a) === '进行中' }">{{ state(a) }}</span><span>{{ a.className }}</span></div>
            <h2><button type="button" :aria-expanded="selected === a.id" :aria-controls="'chapter-' + a.id"
              :title="selected === a.id ? '收起题目目录' : '展开题目目录'" @click="selected = selected === a.id ? '' : a.id">
              {{ a.title }} <ArrowDown aria-hidden="true" />
            </button></h2>
            <p class="deadline">{{ state(a) === '尚未开放' ? '开放' : '截止' }}于 <time :datetime="state(a) === '尚未开放' ? a.opensAt : a.closesAt">{{ assignmentTime(state(a) === '尚未开放' ? a.opensAt : a.closesAt) }}</time>（北京时间）</p>
            <RouterLink v-if="selected === a.id && state(a) === '进行中' && next" class="next-task" :to="problemLink(a, next)">
              <strong>{{ next.progress?.bestScore != null ? '继续作答' : '开始作答' }}</strong>
              <span>{{ next.title }}</span><ArrowRight aria-hidden="true" />
            </RouterLink>
          </div>
        </header>
        <section v-show="selected === a.id" :id="'chapter-' + a.id" class="chapter-pages" :aria-label="a.title + '的题目目录'">
          <header class="index-title"><h3>题目目录</h3><span>{{ a.problems.length }} 道题</span></header>
          <ol>
            <li v-for="(p, i) in a.problems" :key="p.id">
              <RouterLink class="index-row" :to="problemLink(a,p)" :aria-label="p.title + '，' + progressLabel(p)">
                <span class="folio">{{ String(i + 1).padStart(2, '0') }}</span>
                <strong>{{ p.title }}</strong>
                <span class="progress-word" :class="progressTone(p)">{{ progressLabel(p) }}</span>
                <span class="points">{{ p.maxScore }} 分</span><ArrowRight class="row-arrow" aria-hidden="true" />
              </RouterLink>
            </li>
          </ol>
          <footer><span>最高得分 <b>{{ a.score }}</b> / {{ a.maxScore }}</span><small>允许多次提交，每题取最高分</small></footer>
        </section>
      </article>
    </AsyncState>
  </div>
</template>

<style scoped>
.assignment-book { max-width: 1260px; margin: auto; padding: clamp(22px,3.4vw,52px) clamp(16px,4.3vw,68px) 60px; }
.book-heading { display: flex; align-items: center; justify-content: space-between; gap: 18px; margin-bottom: 24px; }
.book-heading h1, .chapter h2, .index-title h3 { font-family: 'Noto Serif SC','Source Han Serif SC','Songti SC',SimSun,serif; }
.book-heading h1 { margin: 0; font-size: clamp(28px,3vw,39px); letter-spacing: -.045em; line-height: 1.3; }
.book-heading p { margin: 5px 0 0; font-size: 12px; color: var(--text-secondary); }
.book-heading p span { margin-inline: 6px; color: var(--accent-border); }
.book-search { width: 180px; flex: none; }
.book-search :deep(.el-input__wrapper) { border-radius: 0; background: transparent; box-shadow: 0 1px var(--border); }
.book-search :deep(.el-input__wrapper.is-focus) { box-shadow: 0 2px var(--accent); }
.chapter { margin-bottom: 20px; }
.chapter-head { position: relative; isolation: isolate; overflow: hidden; background: var(--surface-soft); border-left: 4px solid var(--accent-border); }
.chapter.open .chapter-head { color: #fff; background: #232c57; border-left-color: #868fda; }
.chapter-copy { padding: 16px clamp(18px,3.2vw,44px); position: relative; z-index: 1; }
.open .chapter-copy { padding-block: clamp(22px,2.5vw,36px); max-width: 69%; }
.chapter-meta { display: flex; align-items: baseline; flex-wrap: wrap; gap: 6px 12px; font-size: 12px; color: var(--text-secondary); }
.open .chapter-meta, .open .deadline { color: #d9def6; }
.chapter-meta span:first-child { display: inline-flex; gap: 6px; align-items: center; }
.chapter-meta span:first-child::before { content: ''; width: 6px; height: 6px; border: 1px solid currentColor; border-radius: 50%; }
.chapter-meta span.live::before { border: 0; background: var(--success-text); }
.open .chapter-meta span.live::before { background: #9de2bd; }
.chapter h2 { margin: 7px 0 3px; font-size: 22px; line-height: 1.35; letter-spacing: -.04em; }
.chapter.open h2 { font-size: clamp(28px,3.5vw,50px); }
.chapter h2 button { font: inherit; text-align: left; color: inherit; border: 0; padding: 0; background: transparent; overflow-wrap: anywhere; }
.chapter h2 svg { width: 14px; height: 14px; vertical-align: middle; margin-left: 4px; }
.open h2 svg { transform: rotate(180deg); }
.deadline { font-size: 12px; color: var(--text-muted); margin: 4px 0 0; }
.next-task { display: inline-flex; align-items: center; gap: 12px; border-radius: 2px; background: #e4e5ff; color: #252852; margin-top: 23px; padding: 8px 12px; max-width: 100%; font-size: 13px; }
.next-task span { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.next-task strong { flex: none; }
.next-task svg, .row-arrow { flex: none; width: 15px; height: 15px; }
.next-task:hover { background: #fff; }
.cover-print { position: absolute; z-index: 0; inset: 0 0 0 64%; overflow: hidden; background-color: #384376;
  background-image: linear-gradient(#b9c8ff22 1px, transparent 1px), linear-gradient(90deg,#b9c8ff22 1px,transparent 1px); background-size: 23px 23px;
  clip-path: polygon(14% 0,100% 0,100% 100%,0 100%); }
.cover-rings { position: absolute; top: 53%; left: 50%; width: clamp(142px,15.5vw,232px); aspect-ratio: 1; transform: translate(-55%,-50%) rotate(-12deg) skewY(-5deg); }
.cover-rings i { position: absolute; inset: 0; border-radius: 50%; border: clamp(22px,2.9vw,43px) solid #b7c4ff; mask-image: conic-gradient(from 130deg,#000 0 288deg,transparent 288deg); transform: translate(calc(var(--layer) * 3px),calc(var(--layer) * -2.5px)); }
.cover-rings i:nth-child(even) { border-color: #7776ca; }
.cover-rings i:last-child { border-color: #d9ddff; }
.chapter-pages { background: var(--surface); border: 1px solid var(--border); border-top: 0; padding: 0 clamp(14px,3.2vw,44px); }
.index-title, .chapter-pages footer { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; }
.index-title { padding: 18px 0 10px; border-bottom: 2px solid var(--text-primary); }
.index-title h3 { margin: 0; font-size: 18px; }
.index-title > span, .chapter-pages footer { font-size: 12px; color: var(--text-secondary); }
.chapter-pages ol { list-style: none; padding: 0; margin: 0; }
.index-row { display: grid; grid-template-columns: 36px minmax(0,1fr) minmax(75px,auto) 52px 15px; align-items: center; gap: 12px; min-height: 53px; padding: 7px 2px; border-bottom: 1px solid var(--border-subtle); }
.index-row:is(:hover,:focus-visible) { background: var(--surface-soft); }
.index-row strong { font-weight: 550; overflow-wrap: anywhere; }
.folio { font: italic 20px Georgia,serif; color: var(--accent); }
.points { text-align: right; }
.points, .progress-word { font-size: 12px; color: var(--text-muted); }
.progress-word { display: inline-flex; align-items: center; gap: 6px; }
.progress-word::before { content: ''; flex: none; width: 6px; height: 6px; border: 1px solid currentColor; border-radius: 50%; }
.progress-word.correct { color: var(--success-text); }
.progress-word.wrong { color: var(--danger-text); }
.progress-word.partial { color: var(--warning-text); }
.progress-word:not(.neutral)::before { background: currentColor; }
.row-arrow { color: var(--accent); }
.chapter-pages footer { padding: 13px 0; flex-wrap: wrap; }
.chapter-pages footer b { color: var(--text-primary); margin-left: 4px; }
.chapter-pages footer small { font-size: 12px; }
@media (prefers-reduced-motion:no-preference) {
  .chapter.open .cover-rings i { animation: print-in .38s cubic-bezier(.22,1,.36,1) backwards; animation-delay: calc(var(--layer) * 15ms); }
  @keyframes print-in { from { opacity: 0; translate: -8px 8px; } }
}
@media (max-width:600px) {
  .book-heading { align-items: end; gap: 8px; margin-bottom: 16px; }
  .book-search { width: 124px; }
  .chapter-copy { padding: 14px; }
  .open .chapter-copy { max-width: 78%; padding: 19px 12px 20px 15px; }
  .chapter.open h2 { font-size: 26px; }
  .cover-print { left: 77%; }
  .cover-rings { width: 117px; left: 60%; }
  .next-task { margin-top: 14px; gap: 7px; }
  .index-row { grid-template-columns: 23px minmax(0,1fr) auto 33px; gap: 8px; }
  .index-row .row-arrow { display: none; }
  .progress-word { font-size: 11px; gap: 3px; }
  .chapter-pages footer { gap: 3px 8px; }
}
</style>
