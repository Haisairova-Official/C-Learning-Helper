<script setup lang="ts">
import { useId } from 'vue';
import { Monitor, Moon, Sunny } from '@element-plus/icons-vue';
import { setThemePreference, themePreference } from '../theme';

const group = useId();
const options = [
  { mode: 'light', label: '日间', name: '日间模式', icon: Sunny },
  { mode: 'dark', label: '夜间', name: '夜间模式', icon: Moon },
  { mode: 'system', label: '系统', name: '跟随系统', icon: Monitor },
] as const;
</script>

<template>
  <div class="theme-picker" role="radiogroup" aria-label="外观模式" :data-mode="themePreference">
    <label v-for="option in options" :key="option.mode" :title="option.name">
      <input type="radio" :name="group" :value="option.mode" :checked="themePreference === option.mode"
        :aria-label="option.name" @change="setThemePreference(option.mode)" />
      <span><component :is="option.icon" aria-hidden="true" />{{ option.label }}</span>
    </label>
  </div>
</template>

<style scoped>
.theme-picker {
  --position: 2;
  flex: none;
  position: relative;
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  padding: 2px;
  border: 1px solid var(--border);
  border-radius: 18px;
  background: var(--surface-soft);
}
.theme-picker[data-mode="light"] { --position: 0; }
.theme-picker[data-mode="dark"] { --position: 1; }
.theme-picker::before {
  content: '';
  position: absolute;
  inset: 2px auto 2px 2px;
  width: calc((100% - 4px) / 3);
  border-radius: 14px;
  background: var(--surface);
  box-shadow: 0 0 0 1px var(--accent-border), 0 1px 3px #15182d18;
  transform: translateX(calc(var(--position) * 100%));
}
label { position: relative; cursor: pointer; }
input { position: absolute; inset: 0; width: 100%; height: 100%; margin: 0; opacity: 0; cursor: pointer; }
span { display: flex; align-items: center; justify-content: center; gap: 5px; padding: 5px 9px; border-radius: 14px; color: var(--text-secondary); font-size: 12px; line-height: 16px; }
svg { width: 14px; height: 14px; }
input:checked + span { color: var(--accent); font-weight: 600; }
input:focus-visible + span { outline: 2px solid var(--focus); outline-offset: 2px; }
@media (prefers-reduced-motion: no-preference) {
  .theme-picker::before { transition: transform .28s cubic-bezier(.22,1,.36,1); }
  input:checked + span svg { animation: select-mode .32s ease-out; }
  @keyframes select-mode { from { transform: rotate(-22deg) scale(.85); } }
}
@media (pointer: coarse) { span { min-height: 36px; } }
@media (max-width: 420px) { span { padding-inline: 6px; gap: 3px; } }
</style>
