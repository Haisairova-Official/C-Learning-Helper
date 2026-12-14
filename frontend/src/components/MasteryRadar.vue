<script setup lang="ts">
import { computed } from 'vue';
import type { DimensionMastery } from '../api/chapters';

const props = defineProps<{ dimensions: DimensionMastery[] }>();
const axes = computed(() => props.dimensions.map((dimension, index) => {
  const angle = -Math.PI / 2 + index * 2 * Math.PI / props.dimensions.length;
  const point = (r: number) => ({ x: 150 + r * Math.cos(angle), y: 150 + r * Math.sin(angle) });
  return {
    ...dimension, index: index + 1, end: point(110), label: point(129),
    value: dimension.score === null ? null : point(11 * dimension.score),
  };
}));
const hasArea = computed(() => axes.value.length >= 3 && axes.value.every(axis => axis.value !== null));
const edges = computed(() => {
  if (axes.value.length < 3 || hasArea.value) return [];
  return axes.value.flatMap((axis, i, all) => {
    const next = all[(i + 1) % all.length];
    return axis.value && next.value ? [{ from: axis.value, to: next.value }] : [];
  });
});
const polygon = computed(() => axes.value.map(axis => axis.value && `${axis.value.x},${axis.value.y}`).join(' '));
</script>

<template>
  <div class="mastery-figure">
    <svg v-if="axes.length" viewBox="0 0 300 300" role="img" aria-label="维度掌握度雷达图，满分十分。各轴名称与分数见维度列表。">
      <circle v-for="r in [22,44,66,88,110]" :key="r" cx="150" cy="150" :r="r" class="ring" />
      <line v-for="axis in axes" :key="axis.id" x1="150" y1="150" :x2="axis.end.x" :y2="axis.end.y" class="spoke" />
      <text x="154" y="43" class="scale">10</text>
      <polygon v-if="hasArea" :points="polygon" class="area" />
      <line v-for="(edge,i) in edges" :key="i" :x1="edge.from.x" :y1="edge.from.y" :x2="edge.to.x" :y2="edge.to.y" class="edge" />
      <g v-for="axis in axes" :key="axis.id">
        <line v-if="axes.length < 3 && axis.value" x1="150" y1="150" :x2="axis.value.x" :y2="axis.value.y" class="edge" />
        <circle v-if="axis.value" :cx="axis.value.x" :cy="axis.value.y" r="4" class="value-dot">
          <title>{{ axis.title }} · {{ axis.score?.toFixed(1) }}</title>
        </circle>
        <text :x="axis.label.x" :y="axis.label.y" dominant-baseline="middle" text-anchor="middle" class="axis-label">{{ axis.index }}</text>
      </g>
    </svg>
    <ol aria-label="各维度掌握度">
      <li v-for="axis in axes" :key="axis.id">
        <span class="axis-name"><span class="index" aria-hidden="true">{{ axis.index }}</span>{{ axis.title }}</span>
        <span v-if="axis.score !== null" class="score">{{ axis.score.toFixed(1) }} <small>/ 10</small></span>
        <span v-else class="unrecorded">暂无记录</span>
      </li>
    </ol>
  </div>
</template>

<style scoped>
.mastery-figure { display: grid; grid-template-columns: minmax(190px, 1fr) minmax(160px, 1fr); gap: 1rem 2rem; align-items: center; }
svg { width: 100%; max-width: 380px; justify-self: center; }
.ring, .spoke { fill: none; stroke: var(--border); }
.ring:last-of-type { stroke: var(--text-muted); }
.area { fill: var(--accent-soft); stroke: var(--accent); stroke-width: 2; }
.edge { stroke: var(--accent); stroke-width: 2; }
.value-dot { fill: var(--accent); stroke: var(--surface); stroke-width: 1; }
.axis-label { font: 600 12px system-ui; fill: var(--text-primary); }
.scale { font: 10px system-ui; fill: var(--text-muted); }
ol { list-style: none; padding: 0; margin: 0; }
li { display: flex; justify-content: space-between; align-items: baseline; gap: 12px; border-bottom: 1px solid var(--border); padding: 12px 0; }
.axis-name { min-width: 0; overflow-wrap: anywhere; }
.index { margin-right: 8px; font: 13px monospace; color: var(--text-muted); }
.score { white-space: nowrap; font: 600 19px monospace; color: var(--accent); }
.score small, .unrecorded { font: 12px system-ui; color: var(--text-secondary); white-space: nowrap; }
@media (max-width: 660px) { .mastery-figure { grid-template-columns: minmax(0,1fr); } svg { max-width: 300px; } }
</style>
