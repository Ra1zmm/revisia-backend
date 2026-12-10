import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/**
 * Tous les appels HTTP du frontend. Une seule adresse : l'API Gateway (port 8080),
 * qui route vers auth-service ou quiz-service grâce à Eureka.
 * Le jeton JWT est ajouté automatiquement par auth.interceptor.ts.
 */
@Injectable({ providedIn: 'root' })
export class ApiService {
  readonly base = 'http://localhost:8080';

  constructor(private http: HttpClient) {}

  // ---------- session (localStorage) ----------
  saveSession(res: any): void {
    localStorage.setItem('token', res.token);
    localStorage.setItem('role', res.user.role);
    localStorage.setItem('userId', String(res.user.id));
    localStorage.setItem('fullName', res.user.fullName ?? res.user.email);
  }
  role(): string | null { return localStorage.getItem('role'); }
  userId(): number { return Number(localStorage.getItem('userId')); }
  fullName(): string { return localStorage.getItem('fullName') ?? ''; }
  isLoggedIn(): boolean { return !!localStorage.getItem('token'); }
  logout(): void { localStorage.clear(); }

  // ---------- auth-service ----------
  login(email: string, password: string): Observable<any> {
    return this.http.post(`${this.base}/auth/login`, { email, password });
  }

  // ---------- quiz-service : enseignant ----------
  uploadCourse(file: File, title: string, difficulty: string): Observable<any> {
    const fd = new FormData();
    fd.append('file', file);
    fd.append('title', title);
    fd.append('difficulty', difficulty);
    return this.http.post(`${this.base}/courses`, fd);
  }
  generateQuiz(courseId: number, questionCount: number): Observable<any> {
    return this.http.post(`${this.base}/quizzes/generate`, { courseId, questionCount });
  }
  teacherQuizzes(): Observable<any[]> {
    return this.http.get<any[]>(`${this.base}/quizzes/teacher/${this.userId()}`);
  }
  updateQuestion(id: number, q: any): Observable<any> {
    return this.http.put(`${this.base}/quizzes/questions/${id}`, q);
  }
  deleteQuestion(id: number): Observable<any> {
    return this.http.delete(`${this.base}/quizzes/questions/${id}`);
  }
  publish(quizId: number): Observable<any> {
    return this.http.put(`${this.base}/quizzes/${quizId}/publish`, {});
  }
  notifications(): Observable<any[]> {
    return this.http.get<any[]>(`${this.base}/notifications/${this.userId()}`);
  }
  markRead(id: number): Observable<any> {
    return this.http.put(`${this.base}/notifications/${id}/read`, {});
  }
  /** Statistiques d'un quiz via GraphQL (POST /graphql). */
  dashboard(quizId: number): Observable<any> {
    const query = `query($id: ID!) { dashboard(quizId: $id) { attempts average worstQuestions { questionId questionText errorRate } } }`;
    return this.http.post(`${this.base}/graphql`, { query, variables: { id: quizId } });
  }

  // ---------- quiz-service : commun / étudiant ----------
  questionsOf(quizId: number): Observable<any[]> {
    return this.http.get<any[]>(`${this.base}/quizzes/${quizId}/questions`);
  }
  publishedQuizzes(): Observable<any[]> {
    return this.http.get<any[]>(`${this.base}/quizzes/published`);
  }
  submitAttempt(quizId: number, answers: { questionId: number; chosenOption: string }[]): Observable<any> {
    return this.http.post(`${this.base}/attempts`, { quizId, answers });
  }
  myAttempts(): Observable<any[]> {
    return this.http.get<any[]>(`${this.base}/attempts/student/${this.userId()}`);
  }

  /**
   * Explication IA en direct (Server-Sent Events). EventSource ne peut pas envoyer d'en-tête :
   * le JWT passe donc en paramètre ?token= (accepté uniquement pour /explain par le backend).
   */
  explain(questionId: number, studentAnswer: string): EventSource {
    const token = localStorage.getItem('token') ?? '';
    return new EventSource(`${this.base}/explain/${questionId}?studentAnswer=${encodeURIComponent(studentAnswer)}&token=${encodeURIComponent(token)}`);
  }
}
