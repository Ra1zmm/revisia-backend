import { Component, OnDestroy, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ApiService } from '../../services/api.service';

/** Étudiant : passer un quiz, voir sa note (calculée par le serveur) et demander une explication IA. */
@Component({
  selector: 'app-quiz-attempt', standalone: true, imports: [RouterLink],
  template: `
    @if (result(); as result) {
      <div class="card">
        <h2>Résultat</h2>
        <p class="score">{{ result.score }} / {{ result.total }} — {{ result.noteSur20 }}/20</p>
        @for (d of result.details; track d.questionId) {
          <div class="question" [class.ok]="d.correct" [class.ko]="!d.correct">
            <p><b>{{ d.questionText }}</b></p>
            <p>Votre réponse : {{ d.chosenOption ?? '(aucune)' }} | Bonne réponse : {{ d.correctOption }}</p>
            @if (d.chosenOption) {
              <button (click)="explain(d)" [disabled]="streaming()[d.questionId]">🤖 Explication IA</button>
            }
            @if (explanations()[d.questionId]) { <p class="explanation">{{ explanations()[d.questionId] }}</p> }
          </div>
        }
        <a routerLink="/student/quizzes">← Retour aux quiz</a>
      </div>
    } @else {
      <div class="card">
        <h2>Quiz #{{ quizId }}</h2>
        @for (q of questions(); track q.id; let i = $index) {
          <div class="question">
            <p><b>Q{{ i + 1 }}.</b> {{ q.text }}</p>
            @for (opt of letters; track opt) {
              <label><input type="radio" [name]="'q' + q.id" [value]="opt" (change)="choose(q.id, opt)" /> {{ opt }}. {{ q['option' + opt] }}</label>
            }
          </div>
        }
        <button (click)="submit()" [disabled]="answered() === 0">Valider ({{ answered() }}/{{ questions().length }} réponses)</button>
        @if (error()) { <p class="error">{{ error() }}</p> }
      </div>
    }
  `,
  styles: [`.card { max-width: 800px; margin: 40px auto; padding: 30px; background: white; border-radius: 12px; box-shadow: 0 4px 20px rgba(0,0,0,0.1); } h2 { color: #4f46e5; margin-top: 0; } .question { padding: 15px; border: 1px solid #eee; border-radius: 8px; margin: 10px 0; } .ok { border-left: 4px solid #10b981; } .ko { border-left: 4px solid #ef4444; } label { display: block; padding: 5px 0; cursor: pointer; } button { padding: 10px 20px; background: #4f46e5; color: white; border: none; border-radius: 8px; cursor: pointer; margin-top: 10px; } button:disabled { background: #ccc; } .score { font-size: 28px; color: #4f46e5; text-align: center; } .explanation { background: #f0f9ff; padding: 10px; border-radius: 8px; margin-top: 10px; white-space: pre-wrap; } .error { color: #dc2626; }`]
})
export class QuizAttemptComponent implements OnInit, OnDestroy {
  readonly letters = ['A', 'B', 'C', 'D'];
  quizId = 0;
  // signals : en mode "zoneless" (Angular 22), un signal modifié rafraîchit automatiquement la vue
  questions = signal<any[]>([]); answers = signal<Record<number, string>>({}); result = signal<any>(null);
  error = signal(''); explanations = signal<Record<number, string>>({}); streaming = signal<Record<number, boolean>>({});
  private sources: EventSource[] = [];

  constructor(private api: ApiService, private route: ActivatedRoute) {}

  ngOnInit() {
    this.quizId = Number(this.route.snapshot.paramMap.get('id'));
    // pour un étudiant, le serveur n'envoie PAS la bonne réponse
    this.api.questionsOf(this.quizId).subscribe(q => this.questions.set(q));
  }
  ngOnDestroy() { this.sources.forEach(s => s.close()); }

  answered() { return Object.keys(this.answers()).length; }
  choose(id: number, opt: string) { this.answers.update(a => ({ ...a, [id]: opt })); }

  submit() {
    const answers = Object.entries(this.answers()).map(([id, opt]) => ({ questionId: Number(id), chosenOption: opt }));
    this.api.submitAttempt(this.quizId, answers).subscribe({
      next: (r) => this.result.set(r),  // { score, total, noteSur20, details: [{ correctOption, correct, ... }] }
      error: (e) => this.error.set(e.error?.message ?? 'Erreur')
    });
  }

  /** Flux SSE : le backend envoie des événements nommés "chunk", puis "done" (ou "error"). */
  explain(d: any) {
    const id = d.questionId;
    const append = (txt: string) => this.explanations.update(x => ({ ...x, [id]: (x[id] ?? '') + txt }));
    this.explanations.update(x => ({ ...x, [id]: '' })); this.streaming.update(x => ({ ...x, [id]: true }));
    const es = this.api.explain(d.questionId, d.chosenOption);
    this.sources.push(es);
    const stop = () => { es.close(); this.streaming.update(x => ({ ...x, [id]: false })); };
    es.addEventListener('chunk', (e) => append((e as MessageEvent).data));
    es.addEventListener('done', stop);
    es.addEventListener('error', (e) => {
      const msg = (e as MessageEvent).data;
      if (msg) append(`\n⚠️ ${msg}`);
      stop();
    });
  }
}
