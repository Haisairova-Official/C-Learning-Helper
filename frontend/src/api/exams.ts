import { post, request } from './http';
import type { Classroom, Library, Page, ResultRow } from './types';

export type ExamMode = 'UNIFIED' | 'INDIVIDUAL';
export type ExamStatus = 'UPCOMING' | 'OPEN' | 'CLOSED' | 'AVAILABLE' | 'ACTIVE' | 'SUBMITTED' | 'EXPIRED' | 'ABSENT';
export interface Exam {
  id: string; title: string; className: string; mode: ExamMode; durationMinutes: number | null;
  opensAt: string; closesAt: string; startedAt: string | null; deadline: string | null;
  handedInAt: string | null; status: ExamStatus; serverNow: string; score: number | null; grading:boolean;
}
export interface ExamGrade extends ResultRow { status:ExamStatus; grading:boolean }
export interface ExamDraft {
  title: string; classId: string; libraryId: string; mode: ExamMode; durationMinutes: number | null;
  opensAt: string; closesAt: string;
}
const path = (id: string) => '/exams/' + encodeURIComponent(id);
export const examApi = {
  list: () => request<Exam[]>('/exams'),
  get: (id: string) => request<Exam>(path(id)),
  publish: (input: ExamDraft) => post<Exam>('/teacher/exams', input),
  start: (id: string) => post<Exam>(path(id)+'/start', {}),
  finish: (id: string) => post<Exam>(path(id)+'/finish', {}),
  results: (id: string, page: number) => request<Page<ExamGrade>>(`/teacher/exams/${encodeURIComponent(id)}/results?page=${page}&pageSize=50`),
  libraries: (page: number) => request<Page<Library>>(`/teacher/libraries?page=${page}&pageSize=100`),
  classes: (page: number) => request<Page<Classroom>>(`/classes?page=${page}&pageSize=100`),
};
