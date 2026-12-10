import { Component, OnInit, signal } from '@angular/core';
import { DecimalPipe, PercentPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../../services/api.service';

/** Enseignant : statistiques d'un quiz publié, obtenues par une requête GraphQL. */
@Component({
  selector: 'app-dashboard', standalone: true, imports: [FormsModule, DecimalPipe, PercentPipe],
  template: `
    <div class="card">
      <h2>Tableau de bord</h2>
      <select [(ngModel)]="quizId" (ngModelChange)="load()">
        <option [ngValue]="null" disabled>Choisir un quiz publié…</option>
        @for (q of quizzes(); track q.id) { <option [ngValue]="q.id">#{{ q.id }} – {{ q.title }}</option> }
      </select>
      @if (data(); as data) {
        <p><b>Tentatives :</b> {{ data.attempts }}</p>
        <p><b>Moyenne :</b> {{ data.average === null ? '—' : (data.average | number:'1.1-2') + ' / 20' }}</p>
        <h3>Questions les plus ratées</h3>
        <ul>
          @for (w of data.worstQuestions; track w.questionId) {
            <li>{{ w.questionText }} — <b>{{ w.errorRate | percent }}</b> d'erreurs</li>
          } @empty { <li>Pas encore de réponses.</li> }
        </ul>
      }
      @if (error()) { <p class="error">{{ error() }}</p> }
    </div>
  `,
  styles: [`.card { max-width: 700px; margin: 40px auto; padding: 30px; background: white; border-radius: 12px; box-shadow: 0 4px 20px rgba(0,0,0,0.1); } h2 { color: #4f46e5; margin-top: 0; } select { width: 100%; padding: 10px; border: 1px solid #ddd; border-radius: 8px; margin-bottom: 15px; } .error { color: #dc2626; }`]
})
export class DashboardComponent implements OnInit {
  quizId: number | null = null;
  quizzes = signal<any[]>([]); data = signal<any>(null); error = signal('');

  constructor(private api: ApiService) {}

  ngOnInit() { this.api.teacherQuizzes().subscribe(q => this.quizzes.set(q.filter(x => x.status === 'PUBLIE'))); }

  load() {
    if (this.quizId === null) return;
    this.error.set('');
    this.api.dashboard(this.quizId).subscribe({
      // une réponse GraphQL contient { data } ou { errors }
      next: (r: any) => { this.data.set(r.data?.dashboard); this.error.set(r.errors?.[0]?.message ?? ''); },
      error: () => this.error.set('Erreur de chargement')
    });
  }
}
