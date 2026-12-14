<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { Expand, Fold } from '@element-plus/icons-vue';
import { actor } from './auth';
import { isMock } from './api';
import { workspaceAi } from './aiWorkspace';
import ThemePicker from './components/ThemePicker.vue';
import CourseSidebar from './components/CourseSidebar.vue';

const route = useRoute();
const home = computed(() => actor.value && actor.value.role !== 'STUDENT' ? '/teacher/problems' : '/');
const compact = ref(window.innerWidth <= 760);
const drawerOpen = ref(false);
const preferenceKey = 'cassist.sidebar.collapsed';
let saved = false;
try { saved = localStorage.getItem(preferenceKey) === 'true'; } catch { /* Use the session default. */ }
const collapsed = ref(saved);
const showForAi = ref(false);
const expanded = computed(() => compact.value ? drawerOpen.value : !collapsed.value || showForAi.value);
const toggleLabel = computed(() => expanded.value ? '收起侧栏' : '展开侧栏');

function toggleSidebar() {
  if (compact.value) { drawerOpen.value = !drawerOpen.value; return; }
  collapsed.value = expanded.value;
  showForAi.value = false;
  try { localStorage.setItem(preferenceKey, String(collapsed.value)); } catch { /* Keep the session choice. */ }
}
function closeTransient() {
  drawerOpen.value = false;
  showForAi.value = false;
}
function resize() {
  const next = window.innerWidth <= 760;
  if (next === compact.value) return;
  compact.value = next;
  closeTransient();
}
window.addEventListener('resize', resize);
onBeforeUnmount(() => window.removeEventListener('resize', resize));
watch(() => route.fullPath, closeTransient);
watch(() => workspaceAi.busy, busy => {
  if (!busy) return;
  if (compact.value) drawerOpen.value = true;
  else if (collapsed.value) showForAi.value = true;
});
</script>

<template>
  <div v-if="route.path === '/login'" class="login-shell">
    <div class="login-appearance"><ThemePicker /></div>
    <RouterView />
  </div>
  <div v-else class="classroom" :class="{ folded: !expanded }">
    <header class="masthead">
      <div class="mast-left">
        <button class="sidebar-toggle" type="button" :title="toggleLabel" :aria-label="toggleLabel"
          :aria-expanded="expanded" :aria-controls="compact ? 'mobile-sidebar' : 'desktop-sidebar'" @click="toggleSidebar">
          <component :is="expanded ? Fold : Expand" aria-hidden="true" /><span>{{ toggleLabel }}</span>
        </button>
        <RouterLink class="course-mark" :to="home" aria-label="智针 CPointer 首页"><img :src="'/brand/cpointer.svg?v=2'" width="34" height="34" alt=""><strong>智针 <span>CPointer</span></strong></RouterLink>
        <span class="mast-location">{{ route.meta.title }}</span>
      </div>
      <ThemePicker />
    </header>
    <div class="classroom-body">
      <aside v-if="!compact" id="desktop-sidebar" class="side-track" :inert="!expanded" :aria-hidden="!expanded"><CourseSidebar /></aside>
      <el-drawer v-else v-model="drawerOpen" direction="ltr" title="课程导航" size="min(86vw, 320px)" class="course-drawer">
        <div id="mobile-sidebar" class="drawer-content"><CourseSidebar @navigate="closeTransient" /></div>
      </el-drawer>
      <div class="course-content">
        <div v-if="isMock" class="demo-banner" role="status"><strong>演示模式</strong> · 使用模拟数据，代码不实际运行，AI 内容为示例。</div>
        <main><RouterView :key="route.fullPath" /></main>
      </div>
    </div>
  </div>
</template>

<style scoped>
.login-shell { position: relative; display: flex; flex-direction: column; min-height: 100dvh; }
.login-appearance { position: absolute; z-index: 1; top: 16px; right: 24px; }
@media (max-width: 760px), (max-height: 550px) {
  .login-appearance { position: static; display: flex; justify-content: flex-end; padding: 8px 16px; background: var(--surface); }
}
.classroom { --mast-height: 54px; --side-size: clamp(188px, 16vw, 248px); min-height: 100dvh; }
.masthead { height: var(--mast-height); display: flex; align-items: center; justify-content: space-between; gap: 10px; position: sticky; z-index: 30; top: 0; background: var(--surface); border-bottom: 1px solid var(--border); padding: 0 clamp(14px, 2.3vw, 36px) 0 12px; }
.mast-left, .course-mark { display: flex; align-items: center; }
.mast-left { min-width: 0; gap: 13px; }
.sidebar-toggle { flex: none; width: 36px; height: 36px; display: grid; place-items: center; border: 1px solid transparent; border-radius: 4px; background: transparent; color: var(--text-secondary); }
.sidebar-toggle span { display: none; }
@media (min-width: 960px) {
  .sidebar-toggle { display: flex; align-items: center; justify-content: center; gap: 6px; width: auto; min-width: 88px; padding-inline: 8px; border-color: var(--border); font-size: 12px; }
  .sidebar-toggle span { display: inline; }
}
.sidebar-toggle:hover { background: var(--accent-soft); border-color: var(--accent-border); color: var(--accent); }
.sidebar-toggle svg { width: 20px; height: 20px; }
.course-mark { gap: 8px; color: var(--text-primary); white-space: nowrap; }
.course-mark img { width: 34px; height: 34px; }
.course-mark strong { font-size: 17px; font-weight: 650; }
.course-mark strong span { font-size: .92em; }
.mast-location { padding-left: 15px; margin-left: 3px; border-left: 1px solid var(--border); color: var(--text-muted); font-size: 12px; }
.classroom-body { display: grid; grid-template-columns: var(--side-size) minmax(0,1fr); }
.folded .classroom-body { grid-template-columns: 0 minmax(0,1fr); }
.side-track { min-width: 0; position: sticky; top: var(--mast-height); height: calc(100dvh - var(--mast-height)); overflow: hidden auto; scrollbar-width: thin; align-self: start; border-right: 1px solid var(--border); background: linear-gradient(155deg, var(--rail-wash), var(--sidebar-bg)); }
.side-track > :deep(.course-sidebar) { width: var(--side-size); }
.folded .side-track { visibility: hidden; border: 0; }
.course-content { min-width: 0; }
.drawer-content { height: 100%; }
:global(.course-drawer .el-drawer__body) { padding: 0; }
:global(.course-drawer .el-drawer__header) { margin: 0; padding: 18px 24px; color: var(--text-primary); }
@media (prefers-reduced-motion: no-preference) { .classroom-body { transition: grid-template-columns .24s cubic-bezier(.22,1,.36,1); } }
@media (max-width: 760px) {
  .classroom { --mast-height: 50px; }
  .classroom-body, .folded .classroom-body { display: block; }
  .masthead { padding-inline: 6px 12px; }
  .mast-left { gap: 4px; }
}
@media (prefers-reduced-motion: reduce) {
  :global(.el-drawer-fade-enter-active:has(.course-drawer)), :global(.el-drawer-fade-leave-active:has(.course-drawer)), :global(.course-drawer) { transition-duration: 0s !important; }
}
@media (max-width: 540px) { .mast-location { display: none; } }
@media (max-width: 420px) { .course-mark strong span { display: none; } }
</style>
