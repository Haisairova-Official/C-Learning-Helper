import { post, request } from './http';
import type { Language } from './types';

export interface Dimension { id: string; title: string }
export interface Chapter { id: string; title: string; dimensions: Dimension[] }
export interface DimensionMastery extends Dimension { score: number | null }
export interface ChapterMastery extends Omit<Chapter, 'dimensions'> { dimensions: DimensionMastery[] }
export type ExerciseDifficulty = 'BASIC' | 'STANDARD' | 'ADVANCED';
export interface Generation {
  difficulty?: ExerciseDifficulty | null;
  id: string;
  status: 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'FAILED';
  problemId: string | null;
  message: string | null;
  dimensionId: string;
  libraryId: string;
  inLibrary?: boolean;
  language: Language;
  createdAt: string;
}
export interface ScoringPolicy {
  timingStart: 'OPEN' | 'EDIT';
  timingEnd: 'SUBMIT' | 'ACCEPTED';
  timingMode: 'ACTIVE' | 'ELAPSED';
  crossSession: 'SUM' | 'LATEST';
  resultWeight: number;
  speedWeight: number;
  guidanceWeight: number;
  targetMinutes: number;
  guidanceLimit: number;
  helpMultiplier: number;
  recencyPower: number;
  recencyWeights?: number[] | null;
  repeatPolicy: 'LATEST' | 'BEST' | 'FIRST';
}
export interface ScoringPreset { id: string; name: string; policy: ScoringPolicy }
export type PracticeEvent = 'OPEN' | 'EDIT' | 'TICK' | 'PAUSE';
export interface PracticeContext { assignmentId: string; problemId: string; problemVersionId: string; tabId: string }
export interface QuestionChapter {
  chapterId: string | null;
  chapterTitle: string | null;
  dimensionTitle: string | null;
}
export interface PracticeStatus extends QuestionChapter { helpAvailable: boolean }
const generationPath = (id: string) => `/teacher/chapters/${encodeURIComponent(id)}/generations`;

export const chapterApi = {
  teacherChapters: () => request<Chapter[]>('/teacher/chapters'),
  create: (title: string, dimensions: string[]) => post<Chapter>('/teacher/chapters', { title, dimensions }),
  generations: (id: string) => request<Generation[]>(generationPath(id)),
  generate: (id: string, dimensionId: string, libraryId: string, language: Language, difficulty: ExerciseDifficulty) =>
    post<Pick<Generation, 'id' | 'status'>>(generationPath(id), { dimensionId, libraryId, language, difficulty }),
  studentChapters: () => request<Chapter[]>('/chapters'),
  mastery: (id: string) => request<ChapterMastery>(`/chapters/${encodeURIComponent(id)}/mastery`),
  policy: (id: string) => request<ScoringPolicy>(`/admin/chapters/${encodeURIComponent(id)}/scoring`),
  presets: () => request<ScoringPreset[]>('/admin/scoring-presets'),
  createPreset: (name: string, policy: ScoringPolicy) => post<ScoringPreset>('/admin/scoring-presets', { name, policy }),
  savePolicy: (id: string, policy: ScoringPolicy) => request<ScoringPolicy>(`/admin/chapters/${encodeURIComponent(id)}/scoring`, { method: 'PUT', body: JSON.stringify(policy) }),
  questionChapter: (assignmentId: string, problemId: string, problemVersionId: string) =>
    request<QuestionChapter>('/chapters/problem?' + new URLSearchParams({ assignmentId, problemId, problemVersionId })),
  pulse: (context: PracticeContext, event: PracticeEvent) =>
    request<PracticeStatus>('/practice/pulse', { method: 'POST', body: JSON.stringify({ ...context, event }), keepalive: event === 'PAUSE' }),
};
