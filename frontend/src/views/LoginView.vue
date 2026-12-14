<script setup lang="ts">
import { ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { actor, authError, login } from '../auth';
import { isMock } from '../api';
const router = useRouter(); const route = useRoute();
const username = ref(''); const password = ref(''); const busy = ref(false); const error = ref('');
async function signIn(demo?: string) { busy.value = true; error.value = ''; try { await login(demo || username.value, demo ? '' : password.value); const target = typeof route.query.redirect === 'string' && route.query.redirect.startsWith('/') && !route.query.redirect.startsWith('//') ? route.query.redirect : actor.value?.role === 'STUDENT' ? '/' : '/teacher/problems'; await router.replace(target); } catch (e) { error.value = (e as Error).message; } finally { busy.value = false; } }
</script>
<template>
  <main class="login-page">
    <section class="brand-panel" aria-labelledby="product-name">
      <div class="brand-cover">
        <div class="brand-figure" aria-hidden="true">
          <div class="compass-plate"><img :src="'/brand/cpointer.svg?v=2'" width="256" height="256" alt=""></div>
        </div>
        <div class="brand-type">
          <h1 id="product-name"><span class="name-zh">智针</span> <span lang="en" class="name-en">CPointer</span></h1>
          <p>C 语言智能教学考评平台</p>
        </div>
        <div class="brand-credit" lang="en">SSPU <span>×</span> AkiACG</div>
      </div>
    </section>

    <section class="login-form" aria-labelledby="login-heading">
      <h2 id="login-heading">账号登录</h2>
      <p class="muted">{{ isMock ? '选择一个角色，体验教学与作答流程。' : '使用学校提供的账号登录。' }}</p>
      <el-alert v-if="error || authError" :title="error || authError" type="error" show-icon :closable="false" />
      <template v-if="isMock">
        <div class="demo-notice"><strong>演示模式</strong><p>使用模拟数据，代码不实际运行，AI 内容为示例。刷新后部分记录会重置。</p></div>
        <el-button type="primary" size="large" :loading="busy" @click="signIn('student')">学生演示</el-button>
        <el-button size="large" :disabled="busy" @click="signIn('teacher')">教师演示</el-button>
        <button class="text-button" :disabled="busy" @click="signIn('admin')">管理员演示</button>
      </template>
      <el-form v-else label-position="top" @submit.prevent="signIn()">
        <el-form-item label="账号"><el-input v-model="username" autocomplete="username" placeholder="输入账号" /></el-form-item>
        <el-form-item label="密码"><el-input v-model="password" type="password" autocomplete="current-password" show-password placeholder="输入密码" /></el-form-item>
        <el-button type="primary" native-type="submit" size="large" :loading="busy" :disabled="!username || !password">登录</el-button>
      </el-form>
      <p class="login-foot">{{ isMock ? '所有演示结果均有明确标识。' : '账号问题请联系课程教师或管理员。' }}</p>
    </section>
  </main>
</template>

<style scoped>
.login-page {
  --compass-ink: color-mix(in srgb, var(--text-secondary) 26%, transparent);
  --compass-wash: color-mix(in srgb, var(--forum-blue) 12%, transparent);
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(0, 1fr);
  flex: 1;
  min-height: 0;
  background: radial-gradient(ellipse at 18% 40%, var(--compass-wash), transparent 60%), var(--surface);
}
.brand-panel {
  align-self: center;
  padding: 34px clamp(36px, 6vw, 104px);
  color: var(--text-primary);
}
.brand-cover { max-width: 520px; margin-inline: auto; }
.brand-figure { display: flex; justify-content: flex-end; }
.compass-plate {
  position: relative;
  display: grid;
  place-items: center;
  width: clamp(205px, min(24vw, 37vh), 350px);
  aspect-ratio: 1;
  border-radius: 50%;
  background:
    linear-gradient(var(--compass-ink), var(--compass-ink)) center / 1px 100% no-repeat,
    linear-gradient(var(--compass-ink), var(--compass-ink)) center / 100% 1px no-repeat;
}
.compass-plate::before {
  content: '';
  position: absolute;
  inset: 4%;
  border: 1px solid var(--compass-ink);
  border-radius: inherit;
}
.compass-plate::after {
  content: '';
  position: absolute;
  inset: 4%;
  border-radius: inherit;
  background: repeating-conic-gradient(from -.2deg, var(--compass-ink) 0 .4deg, transparent .4deg 10deg);
  mask: radial-gradient(closest-side, transparent calc(100% - 5px), #000 calc(100% - 4px));
}
.compass-plate img { position: relative; width: 76%; height: auto; }
.brand-type { margin-top: clamp(16px, 3vh, 34px); }
.brand-type h1 {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: .22em;
  margin: 0;
  font-size: clamp(40px, 4.7vw, 78px);
  line-height: 1.13;
}
.name-zh { font-family: 'Noto Serif CJK SC', 'Songti SC', SimSun, serif; font-weight: 700; letter-spacing: -.03em; }
.name-en { font-family: 'Baskerville', 'Times New Roman', serif; font-weight: 400; letter-spacing: -.052em; }
.brand-type p { margin: 14px 0 0; font-size: clamp(14px, 1.16vw, 19px); letter-spacing: .14em; color: var(--text-secondary); }
.brand-credit {
  display: flex;
  align-items: center;
  gap: .7em;
  margin-top: clamp(28px, 6vh, 70px);
  font: 600 11px/1.5 'Segoe UI', sans-serif;
  letter-spacing: .08em;
  color: var(--text-muted);
}
.brand-credit::before { content: ''; width: 28px; height: 1px; margin-right: 4px; background: currentColor; }
.brand-credit span { font-weight: 400; }
.login-form { max-width: calc(100% - 64px); }

@media (max-width: 760px) {
  .login-page {
    display: block;
    padding: clamp(24px, 7vw, 48px) 24px 36px;
    background: radial-gradient(ellipse at 15% 0, var(--compass-wash), transparent 47%), var(--surface);
  }
  .brand-panel, .login-form { width: 100%; max-width: 380px; margin-inline: auto; }
  .brand-panel { padding: 0; }
  .brand-cover { display: flex; align-items: center; gap: 14px; }
  .compass-plate { width: clamp(52px, 14vw, 72px); background: none; }
  .compass-plate::before, .compass-plate::after, .brand-credit { display: none; }
  .compass-plate img { width: 100%; }
  .brand-type { margin: 0; }
  .brand-type h1 { font-size: clamp(27px, 7.5vw, 39px); }
  .brand-type p { margin-top: 4px; font-size: 12px; letter-spacing: .07em; }
  .login-form { margin-block: clamp(36px, 7vh, 68px) 0; }
}
</style>
