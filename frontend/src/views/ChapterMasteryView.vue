<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import { chapterApi, type Chapter, type ChapterMastery } from '../api/chapters';
import { isMock } from '../api';
import AsyncState from '../components/AsyncState.vue';
import MasteryRadar from '../components/MasteryRadar.vue';

const route = useRoute();
const chapters = ref<Chapter[]>([]);
const current = ref<ChapterMastery>();
const loading = ref(false);
const error = ref('');
async function load() {
  loading.value = true;
  error.value = '';
  try {
    chapters.value = await chapterApi.studentChapters();
    const id = String(route.params.chapterId || chapters.value[0]?.id || '');
    current.value = id ? await chapterApi.mastery(id) : undefined;
  } catch (e) { error.value = (e as Error).message; }
  finally { loading.value = false; }
}
onMounted(() => { if (!isMock) void load(); });
</script>

<template>
  <div class="page">
    <div class="page-heading"><h1>章节掌握度</h1></div>
    <p v-if="isMock" class="panel">请登录正式课堂查看个人章节掌握度。</p>
    <AsyncState v-else :loading="loading" :error="error" :empty="!chapters.length" empty-text="已分配的作业中还没有章节练习。" @retry="load">
      <nav class="chapter-links" aria-label="选择章节">
        <RouterLink v-for="chapter in chapters" :key="chapter.id" :to="'/chapters/' + encodeURIComponent(chapter.id)"
          :aria-current="chapter.id === current?.id ? 'page' : undefined">{{ chapter.title }}</RouterLink>
      </nav>
      <section v-if="current" class="panel mastery-card">
        <h2>{{ current.title }}</h2>
        <p>每个维度满分 10 分，取最近完成的 20 道不同练习，越近期的练习权重越高。</p>
        <MasteryRadar :dimensions="current.dimensions" />
      </section>
    </AsyncState>
  </div>
</template>

<style scoped>
.chapter-links { display: flex; flex-wrap: wrap; gap: 6px 18px; margin-bottom: 22px; border-bottom: 1px solid var(--border); }
.chapter-links a { padding: 7px 2px; overflow-wrap: anywhere; color: var(--text-secondary); border-bottom: 2px solid transparent; }
.chapter-links [aria-current] { color: var(--accent); border-color: currentColor; }
.mastery-card h2 { overflow-wrap: anywhere; }
.mastery-card > p { color: var(--text-secondary); font-size: 13px; }
</style>
