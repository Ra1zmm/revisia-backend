import { Component, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ApiService } from '../../services/api.service';

/** Enseignant : dépôt d'un cours PDF puis lancement de la génération du quiz par l'IA. */
@Component({
  selector: 'app-upload-course', standalone: true, imports: [FormsModule],
  template: `
    <div class="card">
      <h2>Déposer un cours</h2>
      <p class="hint">Déposez un PDF : l'IA proposera un quiz que vous relirez avant de le publier.</p>
      <input type="file" accept="application/pdf" (change)="onFile($event)" />
      <input [(ngModel)]="title" placeholder="Titre du cours (optionnel)" />
      <select [(ngModel)]="difficulty"><option value="FACILE">Facile</option><option value="MOYEN">Moyen</option><option value="DIFFICILE">Difficile</option></select>
      <label>Nombre de questions (1-20) : {{ count }}</label>
      <input type="range" min="1" max="20" [(ngModel)]="count" />
      <button (click)="submit()" [disabled]="!file || loading()">{{ loading() ? 'Envoi...' : 'Déposer et générer' }}</button>
      @if (message()) { <p class="message" [class.err]="isError()">{{ message() }}</p> }
    </div>
  `,
  styles: [`.card { max-width: 600px; margin: 40px auto; padding: 30px; background: white; border-radius: 12px; box-shadow: 0 4px 20px rgba(0,0,0,0.1); } h2 { color: #4f46e5; margin-top: 0; } .hint { color: #666; font-size: 13px; margin-bottom: 20px; } input, select { width: 100%; padding: 12px; margin: 10px 0; border: 1px solid #ddd; border-radius: 8px; font-size: 14px; } label { display: block; margin-top: 10px; font-size: 14px; color: #333; } button { width: 100%; padding: 14px; margin-top: 20px; background: #4f46e5; color: white; border: none; border-radius: 8px; font-size: 15px; cursor: pointer; } button:disabled { background: #ccc; cursor: not-allowed; } .message { margin-top: 15px; padding: 10px; background: #ecfdf5; color: #065f46; border-radius: 8px; font-size: 14px; } .message.err { background: #fef2f2; color: #991b1b; }`]
})
export class UploadCourseComponent {
  file?: File; title = ''; difficulty = 'MOYEN'; count = 5;
  loading = signal(false); message = signal(''); isError = signal(false);

  constructor(private api: ApiService, private router: Router) {}

  onFile(e: Event) { this.file = (e.target as HTMLInputElement).files?.[0]; }

  submit() {
    if (!this.file) return;
    this.loading.set(true); this.message.set(''); this.isError.set(false);
    this.api.uploadCourse(this.file, this.title, this.difficulty).subscribe({
      // réponse de POST /courses : { id, teacherId, title, difficulty, contentLength }
      next: (course) => this.api.generateQuiz(course.id, +this.count).subscribe({
        // 202 Accepted : le quiz est EN_GENERATION, l'IA travaille en arrière-plan
        next: () => this.router.navigate(['/teacher/quizzes']),
        error: (e) => this.fail(e, 'Erreur au lancement de la génération')
      }),
      error: (e) => this.fail(e, 'Erreur pendant l\'envoi du PDF')
    });
  }

  private fail(e: any, prefix: string) {
    this.message.set(`${prefix} : ${e.error?.message ?? e.message}`); this.isError.set(true); this.loading.set(false);
  }
}
