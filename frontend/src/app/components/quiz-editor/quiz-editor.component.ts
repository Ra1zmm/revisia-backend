import { Component, OnDestroy, OnInit, computed, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../../services/api.service';

/**
 * Enseignant : "Mes quiz". Relecture, correction, suppression des questions proposées par l'IA,
 * puis publication. Principe : l'IA propose, l'enseignant décide (rien n'est publié automatiquement).
 */
@Component({
  selector: 'app-quiz-editor', standalone: true, imports: [FormsModule],
  template: `
    <div class="card">
      <h2>Mes quiz</h2>
      @if (unread().length) {
        <div class="notifs">
          @for (n of unread(); track n.id) {
            <p>🔔 {{ n.message }} <a (click)="read(n)">OK</a></p>
          }
        </div>
      }
      @if (quizzes().length === 0) { <p>Aucun quiz. Commencez par déposer un cours.</p> }
      <table>
        @for (q of quizzes(); track q.id) {
          <tr [class.sel]="selected()?.id === q.id">
            <td>#{{ q.id }}</td>
            <td>{{ q.title }}</td>
            <td><span class="badge" [class]="q.status">{{ label(q.status) }}</span></td>
            <td>{{ q.questionCount }} question(s)</td>
            <td><button class="small" (click)="open(q)" [disabled]="q.status === 'EN_GENERATION'">Ouvrir</button></td>
          </tr>
        }
      </table>
      @if (generating()) { <p class="hint">⏳ Génération IA en cours… la liste se met à jour toute seule.</p> }
    </div>

    @if (selected(); as selected) {
      <div class="card">
        <h2>{{ selected.title }} <span class="badge" [class]="selected.status">{{ label(selected.status) }}</span></h2>
        @if (editable()) { <p class="hint">Relisez et corrigez les questions proposées par l'IA, puis publiez le quiz.</p> }
        @for (q of questions(); track q.id; let i = $index) {
          <div class="question">
            <b>Q{{ i + 1 }}</b>
            <textarea [(ngModel)]="q.text" [disabled]="!editable()" rows="2"></textarea>
            @for (o of letters; track o) {
              <div class="opt">
                <input type="radio" [name]="'c' + q.id" [value]="o" [(ngModel)]="q.correctOption" [disabled]="!editable()" />
                {{ o }}. <input [(ngModel)]="q['option' + o]" [disabled]="!editable()" />
              </div>
            }
            <textarea [(ngModel)]="q.explanation" [disabled]="!editable()" rows="2" placeholder="Explication"></textarea>
            @if (editable()) {
              <button class="small" (click)="save(q)">Enregistrer</button>
              <button class="small danger" (click)="remove(q)">Supprimer</button>
            }
          </div>
        }
        @if (editable()) {
          <button (click)="publish()" [disabled]="questions().length === 0">✅ Valider et publier le quiz</button>
        }
        @if (message()) { <p class="message">{{ message() }}</p> }
      </div>
    }
  `,
  styles: [`.card { max-width: 900px; margin: 30px auto; padding: 30px; background: white; border-radius: 12px; box-shadow: 0 4px 20px rgba(0,0,0,0.1); } h2 { color: #4f46e5; margin-top: 0; } table { width: 100%; border-collapse: collapse; } td { padding: 8px; border-bottom: 1px solid #eee; font-size: 14px; } tr.sel { background: #eef2ff; } .badge { padding: 3px 8px; border-radius: 10px; font-size: 12px; background: #e5e7eb; } .badge.PUBLIE { background: #d1fae5; color: #065f46; } .badge.BROUILLON { background: #fef3c7; color: #92400e; } .badge.ECHEC { background: #fee2e2; color: #991b1b; } .badge.EN_GENERATION { background: #dbeafe; color: #1e40af; } .question { padding: 12px; border: 1px solid #eee; border-radius: 8px; margin: 12px 0; } .question > b { display: block; } textarea, .opt input:not([type=radio]) { width: 90%; padding: 6px; margin: 4px 0; border: 1px solid #ddd; border-radius: 6px; font-family: inherit; } .opt { margin-left: 10px; } button { padding: 10px 18px; background: #4f46e5; color: white; border: none; border-radius: 8px; cursor: pointer; margin-top: 8px; } button:disabled { background: #ccc; } .small { padding: 5px 12px; font-size: 13px; margin-right: 6px; } .danger { background: #ef4444; } .hint { color: #666; font-size: 13px; } .message { padding: 10px; background: #f0f9ff; border-radius: 8px; } .notifs { background: #fffbeb; padding: 8px 12px; border-radius: 8px; margin-bottom: 12px; font-size: 13px; } .notifs a { cursor: pointer; color: #4f46e5; margin-left: 8px; }`]
})
export class QuizEditorComponent implements OnInit, OnDestroy {
  readonly letters = ['A', 'B', 'C', 'D'];
  // signals : en mode "zoneless" (Angular 22), un signal modifié rafraîchit automatiquement la vue
  quizzes = signal<any[]>([]); unread = signal<any[]>([]); selected = signal<any>(null);
  questions = signal<any[]>([]); message = signal('');
  generating = computed(() => this.quizzes().some(q => q.status === 'EN_GENERATION'));
  editable = computed(() => this.selected()?.status === 'BROUILLON');
  private timer?: ReturnType<typeof setInterval>;

  constructor(private api: ApiService) {}

  ngOnInit() {
    this.refresh();
    // la génération IA peut prendre plusieurs minutes : on rafraîchit toutes les 5 s
    this.timer = setInterval(() => { if (this.generating()) this.refresh(); }, 5000);
  }
  ngOnDestroy() { clearInterval(this.timer); }

  refresh() {
    this.api.teacherQuizzes().subscribe(q => {
      this.quizzes.set(q);
      // garde le quiz ouvert à jour (ex. passé de EN_GENERATION à BROUILLON)
      const open = q.find(x => x.id === this.selected()?.id);
      if (open) this.selected.set(open);
    });
    this.api.notifications().subscribe(n => this.unread.set(n.filter(x => !x.read)));
  }

  label(s: string) {
    return ({ EN_GENERATION: 'génération…', BROUILLON: 'brouillon', PUBLIE: 'publié', ECHEC: 'échec' } as any)[s] ?? s;
  }

  open(q: any) {
    this.selected.set(q); this.message.set('');
    this.api.questionsOf(q.id).subscribe(list => this.questions.set(list));
  }

  save(q: any) {
    const body = { text: q.text, optionA: q.optionA, optionB: q.optionB, optionC: q.optionC, optionD: q.optionD, correctOption: q.correctOption, explanation: q.explanation };
    this.api.updateQuestion(q.id, body).subscribe({
      next: () => this.message.set('Question enregistrée.'),
      error: (e) => this.message.set(e.error?.message ?? 'Erreur')
    });
  }

  remove(q: any) {
    if (!confirm('Supprimer cette question ?')) return;
    this.api.deleteQuestion(q.id).subscribe(() => {
      this.questions.update(list => list.filter(x => x.id !== q.id));
      this.refresh();
    });
  }

  publish() {
    this.api.publish(this.selected().id).subscribe({
      next: (quiz) => { this.selected.set(quiz); this.message.set('Quiz publié : les étudiants peuvent le passer.'); this.refresh(); },
      error: (e) => this.message.set(e.error?.message ?? 'Erreur')
    });
  }

  read(n: any) { this.api.markRead(n.id).subscribe(() => this.unread.update(list => list.filter(x => x.id !== n.id))); }
}
