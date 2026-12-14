<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Collection, Document, Upload, User, DataAnalysis, SwitchButton, Setting } from '@element-plus/icons-vue';
import { ElMessage } from 'element-plus';
import { actor, logout, profile } from '../auth';
import { isMock } from '../api';
import { label } from '../lib/format';
import { accountSubtitle, avatarSource } from '../lib/profile';
import SidebarAi from './SidebarAi.vue';

const emit = defineEmits<{ navigate: [] }>();
const route = useRoute();
const router = useRouter();
const manager = computed(() => actor.value && actor.value.role !== 'STUDENT');
const displayName = computed(() => profile.value?.nickname || profile.value?.displayName || label(actor.value?.role || ''));
const subtitle = computed(() => accountSubtitle(actor.value?.role, profile.value));
const avatar = computed(() => avatarSource(profile.value?.avatarUrl, isMock));
const avatarFailed = ref(false);
watch(avatar, () => { avatarFailed.value = false; });
const nav = computed(() => [
  ...(manager.value ? [
    { to: '/teacher/problems', label: '题库管理', icon: Collection },
    { to: '/teacher/chapters', label: 'AI 出题', icon: Document },
    { to: '/teacher/import', label: '题目导入', icon: Upload },
    { to: '/teacher/assignments', label: '作业发布', icon: Document },
    { to: '/teacher/exams', label: '考试管理', icon: Document },
    { to: '/teacher/classes', label: '教学班级', icon: User },
    { to: '/teacher/results', label: '学习情况', icon: DataAnalysis },
    ...(actor.value?.role === 'ADMIN' ? [{ to: '/admin/users', label: '用户管理', icon: User }, { to: '/admin/chapter-scoring', label: '掌握度评分设置', icon: Setting }] : []),
  ] : [{ to: '/', label: '我的作业', icon: Document }, { to: '/exams', label:'我的考试', icon:Document }, { to: '/chapters', label: '章节掌握度', icon: DataAnalysis }]),
  { to: '/settings', label: '账号设置', icon: Setting },
]);
function active(path: string) {
  return route.path === path || (path === '/' ? route.path.startsWith('/assignments/') : route.path.startsWith(path + '/'));
}
async function signOut() {
  try { await logout(); emit('navigate'); await router.replace('/login'); }
  catch (error) { ElMessage.error((error as Error).message); }
}
</script>

<template>
  <div class="course-sidebar">
    <div class="side-caption">{{ manager ? '教学管理' : '学习空间' }}</div>
    <nav aria-label="主导航">
      <RouterLink v-for="item in nav" :key="item.to" :to="item.to" :class="{ chosen: active(item.to) }" @click="emit('navigate')">
        <component :is="item.icon" aria-hidden="true" />{{ item.label }}
      </RouterLink>
    </nav>
    <SidebarAi />
    <footer>
      <RouterLink to="/settings" class="identity" :aria-label="`${displayName}，账号设置`"
        :title="accountSubtitle(actor?.role, profile, true)" @click="emit('navigate')">
        <span class="portrait"><img v-if="avatar && !avatarFailed" :src="avatar" alt="" @error="avatarFailed = true" /><template v-else>{{ [...displayName][0] || '我' }}</template></span>
        <span class="name"><strong>{{ displayName }}</strong><small>{{ subtitle }}</small></span>
      </RouterLink>
      <button type="button" aria-label="退出登录" title="退出登录" @click="signOut"><SwitchButton aria-hidden="true" /></button>
    </footer>
  </div>
</template>

<style scoped>
.course-sidebar { display: flex; flex-direction: column; min-height: 100%; height: 100%; padding: 26px 14px 14px; color: var(--text-primary); }
.side-caption { flex: none; color: var(--text-muted); margin: 0 12px 13px; font-size: 12px; letter-spacing: .12em; }
nav { display: grid; gap: 4px; flex: none; }
nav a { display: flex; align-items: center; gap: 11px; padding: 10px 13px; border-radius: 3px; font-size: 14px; color: var(--text-secondary); }
nav a:hover, .identity:hover, footer button:hover { background: var(--surface-soft); color: var(--accent); }
nav a.chosen { background: var(--accent-soft); color: var(--accent); box-shadow: inset 3px 0 var(--accent); font-weight: 600; }
svg { flex: none; width: 18px; height: 18px; }
footer { margin-top: auto; padding: 15px 0 0; display: flex; align-items: center; gap: 2px; border-top: 1px solid var(--border); }
.identity { min-width: 0; flex: 1; display: flex; align-items: center; gap: 9px; padding: 4px; border-radius: 4px; }
.portrait { flex: none; width: 32px; height: 32px; display: grid; place-items: center; border-radius: 50%; overflow: hidden; background: var(--accent-soft); color: var(--accent); }
.portrait img { width: 100%; height: 100%; object-fit: cover; }
.name { min-width: 0; }
.name strong { display: block; font-weight: 600; white-space: nowrap; text-overflow: ellipsis; overflow: hidden; }
.name small { display: block; font-size: 11px; color: var(--text-muted); overflow-wrap: anywhere; }
footer button { flex: none; border: 0; background: transparent; color: var(--text-secondary); display: grid; place-items: center; width: 34px; height: 38px; border-radius: 4px; }
@media (max-width: 760px) { .course-sidebar { padding-top: 4px; } }
</style>
