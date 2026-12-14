import { createRouter, createWebHistory } from 'vue-router';
import { actor, authError, clearSession, initAuth } from './auth';
const router = createRouter({ history: createWebHistory(), routes: [
  { path: '/login', component: () => import('./views/LoginView.vue'), meta: { public: true, title: '登录' } },
  { path: '/', component: () => import('./views/AssignmentsView.vue'), meta: { title: '我的作业' } },
  { path: '/exams', component: () => import('./views/ExamsView.vue'), meta: { student:true, title:'我的考试' } },
  { path: '/teacher/exams', component: () => import('./views/ExamsView.vue'), props:{ manager:true }, meta: { manager:true, title:'考试管理' } },
  { name: 'exam-workspace', path: '/exams/:assignmentId/problems/:problemId', component: () => import('./views/WorkspaceView.vue'), meta: { student:true, title:'考试作答' } },
  { path: '/chapters/:chapterId?', component: () => import('./views/ChapterMasteryView.vue'), meta: { student: true, title: '章节掌握度' } },
  { path: '/teacher/chapters', name: 'teacher-generation', component: () => import('./views/TeacherChaptersView.vue'),
    props: route => ({ initialLibraryId: typeof route.query.libraryId === 'string' ? route.query.libraryId : '' }),
    meta: { manager: true, title: 'AI 出题' } },
  { path: '/admin/chapter-scoring', component: () => import('./views/ChapterScoringView.vue'), meta: { admin: true, title: '掌握度评分设置' } },
  { path: '/settings', component: () => import('./views/SettingsView.vue'), meta: { title: '账号设置' } },
  { name: 'workspace', path: '/assignments/:assignmentId/problems/:problemId', component: () => import('./views/WorkspaceView.vue'), meta: { title: '在线作答' } },
  { path: '/teacher/problems', component: () => import('./views/LibrariesView.vue'), meta: { manager: true, title: '题库管理' } },
  { path: '/teacher/problems/:libraryId', component: () => import('./views/ProblemsView.vue'), meta: { manager: true, title: '题目管理' } },
  { path: '/admin/users', component: () => import('./views/UsersView.vue'), meta: { admin: true, title: '用户管理' } },
  { path: '/ai', redirect: ({ query }) => {
    const { assignmentId, problemId } = query;
    if (typeof assignmentId === 'string' && assignmentId.trim() && typeof problemId === 'string' && problemId.trim()) {
      return { name: 'workspace', params: { assignmentId, problemId }, query: {}, hash: '' };
    }
    return { path: '/', query: {}, hash: '' };
  } },
  { path: '/teacher/assignments/:assignmentId/chat', component: () => import('./views/ChatManagementView.vue'), meta: { manager: true, title: '讨论管理' } },
  { path: '/teacher/import', component: () => import('./views/ImportView.vue'), meta: { manager: true, title: '题目导入' } },
  { path: '/teacher/assignments', component: () => import('./views/TeacherAssignmentsView.vue'), meta: { manager: true, title: '作业发布' } },
  { path: '/teacher/classes', component: () => import('./views/ClassesView.vue'), meta: { manager: true, title: '教学班级' } },
  { path: '/teacher/results', component: () => import('./views/ResultsView.vue'), meta: { manager: true, title: '学习情况' } },
  { path: '/:pathMatch(.*)*', redirect: '/' },
] });
router.beforeEach(async to => { await initAuth(); if (!to.meta.public && !actor.value) return { path: '/login', query: { redirect: to.fullPath } }; if (to.meta.admin && actor.value?.role !== 'ADMIN') return actor.value?.role === 'STUDENT' ? '/' : '/teacher/problems'; if (to.meta.student && actor.value?.role !== 'STUDENT') return '/teacher/problems'; if (to.meta.manager && actor.value?.role === 'STUDENT') return '/'; if (to.path === '/login' && actor.value) return actor.value.role === 'STUDENT' ? '/' : '/teacher/problems'; });
window.addEventListener('cassist:session-expired', () => { clearSession(); authError.value = '登录已过期，请重新登录。'; void router.replace('/login'); });
export default router;
