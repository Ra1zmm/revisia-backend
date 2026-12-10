import { Routes } from '@angular/router';
import { LoginComponent } from './components/login/login.component';
import { UploadCourseComponent } from './components/upload-course/upload-course.component';
import { QuizEditorComponent } from './components/quiz-editor/quiz-editor.component';
import { DashboardComponent } from './components/dashboard/dashboard.component';
import { QuizListComponent } from './components/quiz-list/quiz-list.component';
import { QuizAttemptComponent } from './components/quiz-attempt/quiz-attempt.component';
import { roleGuard } from './services/auth.guard';

export const routes: Routes = [
  { path: '', component: LoginComponent },
  // Enseignant
  { path: 'teacher/upload', component: UploadCourseComponent, canActivate: [roleGuard('ENSEIGNANT')] },
  { path: 'teacher/quizzes', component: QuizEditorComponent, canActivate: [roleGuard('ENSEIGNANT')] },
  { path: 'teacher/dashboard', component: DashboardComponent, canActivate: [roleGuard('ENSEIGNANT')] },
  // Étudiant
  { path: 'student/quizzes', component: QuizListComponent, canActivate: [roleGuard('ETUDIANT')] },
  { path: 'student/quiz/:id', component: QuizAttemptComponent, canActivate: [roleGuard('ETUDIANT')] },
  { path: '**', redirectTo: '' },
];
