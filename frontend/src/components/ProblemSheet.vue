<script setup lang="ts">
import type { QuestionChapter } from '../api/chapters';
import type { Problem } from '../api/types';

defineProps<{ problem: Problem; number?: number; practice?: QuestionChapter }>();
</script>

<template>
  <article class="problem-sheet" aria-labelledby="problem-title">
    <header class="sheet-title">
      <span v-if="number" class="sheet-number" :aria-label="'第 ' + number + ' 题'">{{ String(number).padStart(2, '0') }}</span>
      <div><span class="kind">{{ problem.problemType === 'FUNCTION' ? '函数题' : '编程题' }}</span><h1 id="problem-title">{{ problem.title }}</h1></div>
    </header>
    <p v-if="practice?.chapterId" class="chapter-dimension"><RouterLink :to="'/chapters/' + encodeURIComponent(practice.chapterId)">{{ practice.chapterTitle }}</RouterLink><span aria-hidden="true"> / </span>{{ practice.dimensionTitle }}</p>
    <div class="limits"><span>{{ problem.maxScore }} 分</span><span>{{ problem.timeLimitMs }} ms</span><span>{{ problem.memoryLimitMb }} MB</span></div>
    <p class="statement">{{ problem.statement }}</p>
    <section v-if="problem.problemType === 'FUNCTION'" class="contract">
      <h2>函数接口</h2><pre>{{ problem.functionSignature }}</pre><p>仅提交指定函数的实现，无需编写 main 函数。</p>
    </section>
    <dl class="formats">
      <dt>输入格式</dt><dd>{{ problem.inputDescription }}</dd>
      <dt>输出格式</dt><dd>{{ problem.outputDescription }}</dd>
    </dl>
    <section v-for="(sample, i) in problem.samples" :key="i" class="example">
      <h2>样例 {{ i + 1 }}</h2>
      <div class="example-io">
        <div><span>输入</span><pre>{{ sample.input }}</pre></div>
        <div><span>输出</span><pre>{{ sample.output }}</pre></div>
      </div>
      <p v-if="sample.explanation">{{ sample.explanation }}</p>
    </section>
  </article>
</template>

<style scoped>
.problem-sheet { --paper: #fffcf5; --rule: #d9d5c9; min-width: 0; padding: clamp(18px,2vw,32px); background: var(--paper); border: 1px solid var(--rule); border-top: 3px solid var(--text-primary); box-shadow: 0 3px 0 -1px var(--paper),0 4px 0 -1px var(--rule); }
html.dark .problem-sheet { --paper: #202431; --rule: #3e4556; }
.sheet-title { display: flex; align-items: baseline; gap: clamp(12px,1.4vw,24px); }
.sheet-number { color: var(--accent); font: italic clamp(38px,4vw,62px)/1 Georgia,serif; letter-spacing: -.07em; }
.sheet-title > div { min-width: 0; }
.kind { display: block; margin-bottom: 3px; font-size: 12px; color: var(--text-secondary); }
h1 { font-family: 'Noto Serif SC','Source Han Serif SC','Songti SC',SimSun,serif; font-size: clamp(23px,2.1vw,34px); font-weight: 650; letter-spacing: -.04em; line-height: 1.4; margin: 0; overflow-wrap: anywhere; }
.chapter-dimension { margin: 9px 0 0; font-size: 13px; color: var(--text-secondary); overflow-wrap: anywhere; }
.chapter-dimension a { color: var(--accent); text-decoration: underline; text-underline-offset: 3px; }
.limits { display: flex; flex-wrap: wrap; margin: 16px 0 18px; padding-bottom: 12px; border-bottom: 1px solid var(--rule); color: var(--text-secondary); font: 12px/1.5 'SFMono-Regular',Consolas,monospace; gap: 0 12px; }
.limits span + span { padding-left: 12px; border-left: 1px solid var(--rule); }
.statement, dd, .example p { white-space: pre-wrap; overflow-wrap: anywhere; font-size: 15px; line-height: 1.85; }
.statement { margin-bottom: 18px; }
.formats { display: grid; grid-template-columns: max-content minmax(0,1fr); margin: 0; }
dt,dd { margin: 0; padding: 10px 0; border-top: 1px solid var(--rule); }
dt, h2 { font-size: 13px; font-weight: 600; line-height: 1.8; }
dt { padding-right: 14px; }
dd { font-size: 14px; line-height: 1.75; }
.contract { margin: 12px 0 20px; padding: 10px 14px; border-left: 3px solid var(--accent); background: var(--accent-soft); }
.contract pre { white-space: pre-wrap; }
.contract p, .example p { color: var(--text-secondary); font-size: 13px; margin-bottom: 0; }
.example { margin-top: 16px; }
h2 { margin: 0 0 6px; }
.example-io { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); border-block: 1px solid var(--rule); padding: 10px 0; }
.example-io > div { min-width: 0; }
.example-io > div + div { padding-left: 14px; border-left: 1px solid var(--rule); }
.example-io span { font-size: 12px; color: var(--text-secondary); }
.example-io pre { margin: 3px 0 0; padding-right: 8px; overflow: auto; white-space: pre; font-size: 14px; }
@media (min-width:861px) and (prefers-reduced-motion:no-preference) {
  .sheet-title { animation: turn-sheet .32s ease-out; }
  @keyframes turn-sheet { from { opacity: .25; transform: translateX(10px); } }
}
@media (max-width:860px) {
  .problem-sheet { max-height: 44dvh; overflow: auto; scrollbar-width: thin; }
}
</style>
