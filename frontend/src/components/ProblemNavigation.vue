<script setup lang="ts">
import { computed, onMounted, ref, useId } from 'vue';
import type { Assignment } from '../api/types';
import { problemHint, progressLabel, progressTone } from '../lib/problemProgress';
const props = defineProps<{ assignment: Assignment; currentId: string; busy?: boolean }>();
defineEmits<{ navigate: [problemId: string] }>();
const index = computed(() => props.assignment.problems.findIndex(problem => problem.id === props.currentId));
const previous = computed(() => index.value > 0 ? props.assignment.problems[index.value - 1] : undefined);
const next = computed(() => index.value >= 0 ? props.assignment.problems[index.value + 1] : undefined);
const track = ref<HTMLOListElement>();
const directoryOpen = ref(false);
const directoryId = useId();
const progressMarks: Record<string, string> = { wrong: '×', partial: '◐', correct: '✓' };
onMounted(() => {
  const viewport = track.value?.parentElement;
  const step = track.value?.querySelector('[aria-current="step"]');
  if (viewport && step && viewport.scrollWidth > viewport.clientWidth) {
    viewport.scrollLeft += step.getBoundingClientRect().left - viewport.getBoundingClientRect().left - (viewport.clientWidth - step.clientWidth) / 2;
  }
});
</script>

<template>
  <nav class="problem-navigation" :aria-label="assignment.exam ? '考试题目导航' : '作业集题目导航'">
    <div class="problem-navigation-top">
      <div class="problem-navigation-context">
        <RouterLink :to="assignment.exam ? '/exams' : '/'" class="return-link" :aria-label="assignment.exam ? '返回考试' : '返回作业'">←</RouterLink>
        <strong :title="assignment.title">{{ assignment.title }}</strong>
      </div>
      <div class="problem-navigation-actions">
        <button class="adjacent-button" type="button" :disabled="busy || !previous" :title="previous?.title || '已经是第一题'" @click="previous && $emit('navigate', previous.id)">← 上一题</button>
        <span class="problem-position" aria-live="polite">{{ index >= 0 ? `${index + 1} / ${assignment.problems.length}` : '不在当前作业中' }}</span>
        <button class="adjacent-button" type="button" :disabled="busy || !next" :title="next?.title || '已经是最后一题'" @click="next && $emit('navigate', next.id)">下一题 →</button>
      </div>
    </div>
    <div class="problem-navigation-strip">
      <div class="problem-track-scroll">
        <ol ref="track" class="problem-track" aria-label="点击题号跳转">
          <li v-for="(p, i) in assignment.problems" :key="p.id">
            <button type="button" class="problem-step" :class="[progressTone(p), { current: p.id === currentId }]"
              :data-progress="p.progress?.status || 'UNKNOWN'" :disabled="busy"
              :aria-current="p.id === currentId ? 'step' : undefined" :aria-label="problemHint(p, i)" :title="problemHint(p, i)"
              @click="$emit('navigate', p.id)">
              {{ i + 1 }}<span v-if="['wrong','partial','correct'].includes(progressTone(p))" class="progress-mark" aria-hidden="true">{{ progressMarks[progressTone(p)] }}</span><span v-if="p.progress?.pending" class="pending-indicator" aria-hidden="true">·</span>
            </button>
          </li>
        </ol>
      </div>
      <button type="button" class="directory-toggle" :aria-expanded="directoryOpen" :aria-controls="directoryId" @click="directoryOpen = !directoryOpen">题目目录 <span class="directory-chevron" :class="{ expanded: directoryOpen }" aria-hidden="true">⌄</span></button>
    </div>
    <div :id="directoryId" class="directory-collapse" :class="{ expanded: directoryOpen }" :inert="!directoryOpen" :aria-hidden="!directoryOpen">
      <div class="directory-clip">
        <div class="progress-legend" aria-label="题目状态说明">
          <span><i class="neutral"></i>未提交</span><span><i class="wrong"></i>全部错误</span>
          <span><i class="partial"></i>部分正确</span><span><i class="correct"></i>全部正确</span>
          <small>按历史最佳成绩显示</small>
        </div>
        <div class="directory-grid">
          <button v-for="(p, i) in assignment.problems" :key="p.id" type="button" class="directory-item"
            :class="{ selected: p.id === currentId }" :style="{ '--item-order': Math.min(i, 5) }" :disabled="busy" :title="problemHint(p, i)"
            :aria-current="p.id === currentId ? 'step' : undefined" @click="$emit('navigate', p.id)">
            <span class="directory-number" :class="progressTone(p)">{{ i + 1 }}</span>
            <span class="directory-description"><strong>{{ p.title }}</strong><small>{{ progressLabel(p) }}<template v-if="p.progress?.bestScore != null"> · {{ p.progress.bestScore }} / {{ p.maxScore }} 分</template></small></span>
            <span v-if="p.id === currentId" class="current-label">当前题</span>
          </button>
        </div>
      </div>
    </div>
  </nav>
</template>
<style scoped>
.problem-navigation { min-width: 0; padding: 0 0 12px; margin-bottom: 28px; border-bottom: 1px solid var(--border); }
.problem-navigation-top, .problem-navigation-strip { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.problem-navigation-context { min-width: 0; display: flex; align-items: center; gap: 12px; }
.problem-navigation-context strong { font-size: 15px; font-weight: 600; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.return-link { color: var(--text-secondary); font-size: 20px; padding: 0 4px; }
.return-link:hover { color: var(--accent); }
.problem-navigation-actions { display: flex; align-items: center; gap: 12px; flex-shrink: 0; }
.problem-position { font-size: 12px; color: var(--text-muted); white-space: nowrap; font-variant-numeric: tabular-nums; }
.adjacent-button { padding: 6px 8px; border: 0; background: transparent; color: var(--text-secondary); font-size: 12px; white-space: nowrap; border-radius: 4px; transition: color .2s, background .2s; }
.adjacent-button:hover:not(:disabled) { background: var(--accent-soft); color: var(--accent); }
.adjacent-button:disabled { opacity: .4; cursor: not-allowed; }
.problem-navigation-strip { margin-top: 8px; }
.problem-track-scroll { min-width: 0; overflow-x: auto; scrollbar-width: thin; }
.problem-track { display: flex; align-items: center; gap: 17px; width: max-content; padding: 5px; margin: 0; list-style: none; }
.problem-track li { position: relative; width: 32px; height: 34px; flex: 0 0 32px; display: grid; place-items: center; }
.problem-track li:not(:last-child)::after { content: ''; position: absolute; top: 16px; left: 37px; width: 8px; height: 1px; background: var(--border); }
.problem-step { position: relative; display: grid; place-items: center; width: 30px; height: 25px; padding: 0; border: 1px solid; border-radius: 4px; font-size: 12px; font-weight: 600; font-variant-numeric: tabular-nums; transition: background .2s, border-color .2s, transform .2s; }
.problem-step.current { width: 32px; height: 32px; border-radius: 50%; outline: 1px solid var(--text-secondary); outline-offset: 3px; font-size: 14px; }
.problem-step:hover:not(:disabled) { transform: translateY(-2px); }
.problem-step:disabled, .directory-item:disabled { cursor: wait; opacity: .7; }
.neutral { background: var(--surface); border-color: var(--border); color: var(--text-secondary); }
.wrong { background: var(--danger-soft); border-color: var(--danger-border); color: var(--danger-text); }
.partial { background: var(--warning-soft); border-color: var(--warning-border); color: var(--warning-text); }
.correct { background: var(--success-soft); border-color: var(--success-border); color: var(--success-text); }
.progress-mark { position: absolute; right: -5px; bottom: -5px; background: inherit; border: 1px solid currentColor; border-radius: 50%; width: 13px; height: 13px; display: grid; place-items: center; font: 10px/1 sans-serif; }
.pending-indicator { position: absolute; right: -4px; top: -8px; font-size: 26px; line-height: 18px; color: var(--accent); animation: pending-breathe 1.4s ease-in-out infinite; }
.directory-toggle { display: flex; align-items: center; gap: 8px; flex-shrink: 0; padding: 8px 0 8px 12px; border: 0; background: transparent; color: var(--text-secondary); font-size: 12px; }
.directory-chevron { transition: transform .2s; }
.directory-chevron.expanded { transform: rotate(180deg); }
.progress-legend { display: flex; align-items: center; gap: 16px; flex-wrap: wrap; padding: 16px 0 12px; font-size: 12px; color: var(--text-secondary); }
.progress-legend span { display: inline-flex; align-items: center; gap: 5px; }
.progress-legend i { display: inline-block; width: 8px; height: 8px; border: 1px solid; border-radius: 2px; }
.progress-legend small { font-size: 12px; color: var(--text-muted); }
.directory-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(230px, 1fr)); gap: 6px; max-height: 270px; overflow-y: auto; }
.directory-item { display: flex; align-items: center; gap: 10px; padding: 11px; min-width: 0; text-align: left; background: transparent; border: 1px solid transparent; border-radius: 4px; transition: background .2s; }
.directory-item:hover:not(:disabled), .directory-item.selected { background: var(--surface); border-color: var(--border-subtle); }
.directory-number { display: grid; place-items: center; width: 26px; height: 26px; flex: 0 0 26px; border: 1px solid; border-radius: 4px; font-size: 12px; }
.directory-description { min-width: 0; }
.directory-description strong { display: block; font-size: 13px; font-weight: 500; color: var(--text-primary); overflow-wrap: anywhere; }
.directory-description small { display: block; font-size: 12px; color: var(--text-muted); margin-top: 3px; }
.current-label { font-size: 12px; color: var(--accent); margin-left: auto; white-space: nowrap; }
.directory-collapse { display: grid; grid-template-rows: 0fr; opacity: 0; transition: grid-template-rows .25s, opacity .2s; }
.directory-collapse.expanded { grid-template-rows: 1fr; opacity: 1; }
.directory-clip { min-height: 0; overflow: hidden; }
@media (prefers-reduced-motion: no-preference) {
  .directory-collapse { transition: grid-template-rows .32s cubic-bezier(.22,1,.36,1), opacity .22s; }
  .directory-collapse.expanded .directory-item { animation: reveal-item .34s cubic-bezier(.22,1,.36,1) backwards; animation-delay: calc(var(--item-order) * 32ms); }
  .problem-step.current { animation: select-step .38s cubic-bezier(.22,1,.36,1); }
  @keyframes select-step { from { transform: scale(.8); outline-offset: 0; } 65% { transform: scale(1.06); } }
  @keyframes reveal-item { from { opacity: 0; transform: translateY(-9px); } }
}
@keyframes pending-breathe { 50% { opacity: .35; } }
@media (min-width: 1180px) {
  .problem-navigation { display: grid; grid-template-columns: minmax(140px,1fr) minmax(110px,1fr) auto auto; align-items: center; column-gap: 16px; margin-bottom: 18px; }
  .problem-navigation-top, .problem-navigation-strip { display: contents; }
  .problem-navigation-context { grid-area: 1 / 1; }
  .problem-track-scroll { grid-area: 1 / 2; }
  .problem-navigation-actions { grid-area: 1 / 3; }
  .directory-toggle { grid-area: 1 / 4; }
  .directory-collapse { grid-column: 1 / -1; }
}
@media (max-width: 600px) {
  .problem-navigation { margin-bottom: 20px; }
  .adjacent-button, .directory-toggle { min-height: 36px; }
  .problem-navigation-top { gap: 8px; }
  .problem-navigation-context { gap: 5px; }
  .problem-navigation-context strong { font-size: 13px; }
  .problem-navigation-actions { gap: 2px; }
  .problem-position { display: none; }
  .adjacent-button { padding-inline: 4px; }
  .directory-grid { grid-template-columns: 1fr; }
}
@media (prefers-reduced-motion: reduce) { *, *::before, *::after { animation: none !important; transition: none !important; } }
</style>
