<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue';
import { workspaceAi } from '../aiWorkspace';
import { aiFailureMessage } from '../lib/ai';
const tino=computed(()=>workspaceAi.style==='TINO');
const collapsed=ref(false);
const bodyId=useId();
watch(() => workspaceAi.busy, busy => { if (busy) collapsed.value = false; });
</script>
<template><section v-if="workspaceAi.active" id="sidebar-ai" :class="['sidebar-ai', { 'has-response': !collapsed && (workspaceAi.analysis || workspaceAi.busy) }]" aria-label="AI 排错对话框"><header><button type="button" :aria-expanded="!collapsed" :aria-controls="bodyId" @click="collapsed=!collapsed"><span>{{tino?'小侦探Tino':'AI 排错指导'}}</span><span aria-hidden="true" class="collapse-chevron" :class="{ collapsed }">⌄</span></button><span v-if="workspaceAi.busy" class="thinking-dot" aria-hidden="true"/></header><div :id="bodyId" v-show="!collapsed" class="ai-body"><div class="ai-dialogue" tabindex="0" aria-label="AI 指导内容" aria-live="polite"><p v-if="workspaceAi.contextError" class="ai-failure" role="alert">{{workspaceAi.contextError}}</p><p v-else-if="!workspaceAi.ready" class="ai-idle">正在读取作业设置…</p><p v-else-if="!workspaceAi.problemTitle" class="ai-idle">选择题目后，可在这里查看 AI 排错指导。</p><p v-else-if="!workspaceAi.enabled" class="ai-idle">教师未开放本作业的 AI 辅助。</p><p v-else-if="workspaceAi.busy" class="ai-idle" role="status">正在分析当前代码…</p><p v-else-if="workspaceAi.error" class="ai-failure" role="alert">{{workspaceAi.error}}</p><p v-else-if="workspaceAi.analysis?.status==='FAILED'" class="ai-failure" role="alert">{{aiFailureMessage(workspaceAi.analysis.errorCode)}}</p><template v-else-if="workspaceAi.analysis?.status==='COMPLETED'"><p class="ai-summary">{{workspaceAi.analysis.summary}}</p><article v-for="(finding,index) in workspaceAi.analysis.findings" :key="index"><small>{{finding.category}}<template v-if="finding.startLine!==null"> · 第 {{finding.startLine}} 行</template></small><p>{{finding.reason}}</p><p class="ai-hint">{{finding.hint}}</p></article></template><p v-else class="ai-idle">暂无指导内容。</p><p v-if="workspaceAi.codeChanged && (workspaceAi.analysis||workspaceAi.busy)" class="snapshot-note">代码已修改，当前指导对应上次发送的代码。</p></div><div v-if="tino" class="tino-stage"><div class="tino-sprite" role="img" aria-label="带着放大镜的小侦探 Tino"/></div></div></section></template>
<style scoped>
.sidebar-ai { display: flex; flex: 0 1 auto; min-height: 0; flex-direction: column; margin: 30px 0 24px; overflow: hidden; border-top: 1px solid var(--border); padding-top: 20px; }
.ai-body { display: flex; flex-direction: column; min-height: 0; overflow: hidden; }
.sidebar-ai header button { display: flex; align-items: center; justify-content: space-between; flex: 1; gap: 8px; padding: 0; color: inherit; font: inherit; background: transparent; border: 0; text-align: left; }
.collapse-chevron { transition: transform .2s; font-size: 12px; font-weight: 400; }
.collapse-chevron.collapsed { transform: rotate(-90deg); }
.sidebar-ai header { display: flex; align-items: center; justify-content: space-between; color: var(--text-primary); font-size: 13px; font-weight: 600; padding: 0 6px 12px; flex-shrink: 0; }
.ai-dialogue { overflow: auto; min-height: 0; max-height: 55dvh; padding: 13px 12px; background: var(--accent-soft); border-left: 2px solid var(--forum-purple); color: var(--text-primary); font-size: 13px; line-height: 1.85; scrollbar-width: thin; scrollbar-color: var(--accent-border) transparent; }
.has-response .ai-dialogue { overscroll-behavior: contain; background: var(--surface); }
.ai-dialogue p { margin: 0; white-space: pre-wrap; overflow-wrap: anywhere; }
.ai-dialogue article { border-top: 1px solid var(--border); margin-top: 16px; padding-top: 14px; }
.ai-dialogue article small { color: var(--accent); font-size: 11px; }
.ai-dialogue article p { margin-top: 6px; }
.ai-dialogue .ai-hint { color: var(--text-secondary); }
.ai-dialogue .ai-idle { color: var(--text-secondary); }
.ai-dialogue .ai-failure { color: var(--danger-text); }
.ai-dialogue .snapshot-note { color: var(--warning-text); font-size: 11px; margin-top: 12px; }
.tino-stage { display: flex; justify-content: center; flex-shrink: 0; padding-top: 12px; }
.tino-sprite { width: 96px; height: 104px; background-image: url('../assets/tino-spritesheet.png'); background-size: 768px 1144px; background-repeat: no-repeat; animation: tino-idle 2.4s steps(6) infinite; }
.thinking-dot { width: 6px; height: 6px; border-radius: 50%; background: var(--accent); animation: thinking 1s ease-in-out infinite alternate; }
@keyframes tino-idle { to { background-position: -576px 0; } }
@media (prefers-reduced-motion: no-preference) {
  .ai-dialogue .ai-summary, .ai-dialogue article { animation: response-arrive .36s ease-out backwards; }
  .ai-dialogue article { animation-delay: .07s; }
  @keyframes response-arrive { from { opacity: 0; transform: translateX(-10px); } }
}
@keyframes thinking { to { opacity: .3; } }
@media (min-width: 761px) and (max-width: 1100px) { .ai-dialogue { padding-inline: 8px; } }
@media (max-width: 760px) {
  .sidebar-ai { padding-top: 10px; }
  .sidebar-ai.has-response { flex: 0 1 auto; }
  .has-response .ai-body, .has-response .ai-dialogue { flex: 0 1 auto; }
  .sidebar-ai header { padding-bottom: 6px; }
  .ai-dialogue { padding: 8px 12px; max-height: 48dvh; font-size: 12px; }
}
@media (prefers-reduced-motion: reduce) { .tino-sprite, .thinking-dot { animation: none; } }
</style>
