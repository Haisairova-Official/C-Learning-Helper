<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as monaco from 'monaco-editor/editor/editor.api';
import 'monaco-editor/languages/definitions/cpp/register';
import EditorWorker from 'monaco-editor/editor/editor.worker?worker';
import type { Language } from '../api/types';
import { languageLabel } from '../lib/problemCode';
import { colorScheme } from '../theme';
const props = defineProps<{ modelValue: string; readOnly?: boolean; language?: Language }>();
const emit = defineEmits<{ 'update:modelValue': [string] }>();
const host = ref<HTMLElement>(); let editor: monaco.editor.IStandaloneCodeEditor | undefined;
function applyEditorTheme() {
  const dark = colorScheme.value === 'dark';
  const palette = getComputedStyle(document.documentElement);
  const color = (token: string) => palette.getPropertyValue(token).trim();
  monaco.editor.defineTheme('classroom', {
    base: dark ? 'vs-dark' : 'vs', inherit: true,
    rules: [
      { token: 'keyword', foreground: dark ? 'c5a8ff' : '654299' },
      { token: 'keyword.directive', foreground: dark ? 'c5a8ff' : '654299' },
      { token: 'string', foreground: dark ? 'f1c192' : '865419' },
      { token: 'number', foreground: dark ? 'f1c192' : '865419' },
      { token: 'comment', foreground: dark ? 'a3afcc' : '586685' },
    ],
    colors: {
      'editor.background': color('--code-bg'),
      'editor.foreground': color('--text-primary'),
      'editorLineNumber.foreground': color('--text-muted'),
      'editorLineNumber.activeForeground': color('--accent'),
      'editor.lineHighlightBorder': '#00000000',
      'editor.lineHighlightBackground': color('--code-line'),
      'editorCursor.foreground': color('--accent'),
      'editor.selectionBackground': color('--code-selection'),
      'editor.inactiveSelectionBackground': color('--code-inactive-selection'),
    },
  });
  monaco.editor.setTheme('classroom');
}
onMounted(() => {
  (self as typeof self & { MonacoEnvironment?: monaco.Environment }).MonacoEnvironment = { getWorker: () => new EditorWorker() };
  applyEditorTheme();
  editor = monaco.editor.create(host.value!, { value: props.modelValue, language: 'cpp', theme: 'classroom', automaticLayout: true, minimap: { enabled: false }, overviewRulerLanes: 0, hideCursorInOverviewRuler: true, bracketPairColorization: { enabled: false }, fontSize: 14, lineHeight: 24, fontFamily: "'SFMono-Regular', Consolas, 'Liberation Mono', monospace", scrollBeyondLastLine: false, padding: { top: 16 }, tabSize: 4, readOnly: props.readOnly, ariaLabel: `${languageLabel(props.language || 'C17')} 代码编辑器`, wordWrap: 'on', fixedOverflowWidgets: true });
  editor.onDidChangeModelContent(() => emit('update:modelValue', editor!.getValue()));
});
watch(() => props.modelValue, value => { if (editor && editor.getValue() !== value) editor.setValue(value); });
watch(colorScheme, () => { if (editor) applyEditorTheme(); });
onBeforeUnmount(() => { const model = editor?.getModel(); editor?.dispose(); model?.dispose(); });
</script>
<template><div ref="host" class="code-editor" /></template>
