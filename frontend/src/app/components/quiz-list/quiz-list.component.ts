import { Component, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiService } from '../../services/api.service';

/** Étudiant : quiz publiés + historique de ses notes. */
@Component({
  selector: 'app-quiz-list', standalone: true, imports: [RouterLink],
  template: `
    <div class="card">
      <h2>Quiz disponibles</h2>
      @for (q of quizzes(); track q.id) {
        <div class="quiz-item">
          <div><h3>{{ q.title }}</h3><p>{{ q.questionCount }} question(s)</p></div>
          <a [routerLink]="['/student/quiz', q.id]" class="btn">Passer ce quiz</a>
        </div>
      } @empty { <p>Aucun quiz publié pour l'instant.</p> }
    </div>
    <div class="card">
      <h2>Mes résultats</h2>
      @for (a of attempts(); track a.attemptId) {
        <p>{{ a.quizTitle }} : <b>{{ a.score }}/{{ a.total }}</b> ({{ a.noteSur20 }}/20)</p>
      } @empty { <p>Aucune tentative pour l'instant.</p> }
    </div>
  `,
  styles: [`.card { max-width: 700px; margin: 30px auto; padding: 30px; background: white; border-radius: 12px; box-shadow: 0 4px 20px rgba(0,0,0,0.1); } h2 { color: #4f46e5; margin-top: 0; } .quiz-item { display: flex; justify-content: space-between; align-items: center; padding: 15px; border: 1px solid #eee; border-radius: 8px; margin: 10px 0; } .quiz-item h3 { margin: 0; font-size: 16px; } .quiz-item p { margin: 5px 0 0; color: #888; font-size: 13px; } .btn { padding: 10px 20px; background: #4f46e5; color: white; text-decoration: none; border-radius: 8px; font-size: 14px; }`]
})
export class QuizListComponent implements OnInit {
  quizzes = signal<any[]>([]); attempts = signal<any[]>([]);

  constructor(private api: ApiService) {}

  ngOnInit() {
    this.api.publishedQuizzes().subscribe(q => this.quizzes.set(q));
    this.api.myAttempts().subscribe(a => this.attempts.set(a));
  }
}
