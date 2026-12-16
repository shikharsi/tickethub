# Angular 17 Crash Course (for someone who knows NgModule Angular)

Goal: get you from "NgModule Angular, 3 years ago" to "can write TicketHub UI" in ~1 to 2 days.
Every example uses the TicketHub domain (movies, shows, seats, booking, tickets).

How to use: read a section, then do the mini-exercise at the end of it. Do not skip the exercises.

---

## 0. Setup

```bash
node -v                      # need 18.13+ (20 LTS recommended)
npm i -g @angular/cli@17
ng new tickethub-ui --routing --style=scss --ssr=false   # STANDALONE by default; --ssr=false skips the SSR/hydration prompt (not needed for TicketHub)
cd tickethub-ui
ng serve
```

Note: `ng new` in v17 has no `app.module.ts`. If you see one, you are on an old project.

---

## 1. The one big idea: Standalone replaces NgModule

**Old:** components were declared in a module, and the module imported what the template needed.
**New:** each component declares what its own template needs.

```ts
// OLD (NgModule)
@NgModule({
  declarations: [MovieCardComponent],
  imports: [CommonModule, RouterModule],
})
export class MovieModule {}

// NEW (standalone)
@Component({
  selector: 'app-movie-card',
  standalone: true,                     // <-- this one flag removes the module
  imports: [RouterLink, DatePipe],      // <-- only what THIS template uses
  templateUrl: './movie-card.component.html',
})
export class MovieCardComponent {}
```

Why it matters (interview): less boilerplate, better tree-shaking, easier lazy loading, and each
component's dependencies are visible in one place.

Mini-exercise: generate `ng g c movie-card`, and see that it is standalone. Import `DatePipe` and use `{{ date | date }}`.

---

## 2. Bootstrapping: `main.ts` + `app.config.ts`

```ts
// main.ts  (replaces platformBrowserDynamic().bootstrapModule(AppModule))
bootstrapApplication(AppComponent, appConfig).catch(console.error);
```

```ts
// app.config.ts  (replaces the providers/imports array of AppModule)
export const appConfig: ApplicationConfig = {
  providers: [
    provideRouter(routes, withComponentInputBinding()),   // was RouterModule.forRoot
    provideHttpClient(withInterceptors([authInterceptor])), // was HttpClientModule
    provideAnimations(),                                   // was BrowserAnimationsModule
  ],
};
```

Rule of thumb: old `XModule` import in AppModule becomes a `provideX()` function here.

---

## 3. Components, inputs and outputs

```ts
@Component({ selector: 'app-seat', standalone: true, template: `
  <button [class.taken]="seat.taken" (click)="picked.emit(seat)">{{ seat.label }}</button>` })
export class SeatComponent {
  @Input({ required: true }) seat!: Seat;      // classic, works in 17
  @Output() picked = new EventEmitter<Seat>();
}
```

Newer signal-based API (Angular 17.1+ inputs, 17.3+ output):
```ts
seat = input.required<Seat>();     // read as seat()
picked = output<Seat>();           // picked.emit(...)
```
Know both. Most existing code uses `@Input`.

---

## 4. New template control flow (replaces `*ngIf`, `*ngFor`, `ngSwitch`)

```html
@if (movies().length) {
  <ul>
    @for (m of movies(); track m.id) {        <!-- track is REQUIRED (like trackBy, but mandatory) -->
      <li>{{ m.title }}</li>
    } @empty {
      <li>No movies</li>
    }
  </ul>
} @else {
  <p>Loading...</p>
}

@switch (booking().status) {
  @case ('HELD')      { <span>Pay within 5 min</span> }
  @case ('CONFIRMED') { <span>Enjoy!</span> }
  @default            { <span>-</span> }
}
```

Why `track` matters: Angular reuses DOM nodes for items with the same key, so only the changed items re-render. The seat map has 200+ items, so `track seat.id` is a real performance point.

---

## 5. `@defer`: lazy-load part of a template

```html
@defer (on viewport) {
  <app-reviews [movieId]="id" />            <!-- JS for this is downloaded only when scrolled into view -->
} @placeholder { <p>Reviews...</p> }
  @loading (minimum 300ms) { <spinner /> }
  @error { <p>Could not load</p> }
```
Triggers: `on idle`, `on viewport`, `on interaction`, `on hover`, `on timer(2s)`, `when condition`.
Interview line: "I use @defer for below-the-fold widgets to cut the initial bundle."

---

## 6. Signals (the biggest new concept)

A signal is a value that notifies whoever reads it when it changes.

```ts
selectedSeats = signal<Seat[]>([]);                         // writable
count = computed(() => this.selectedSeats().length);         // derived, cached, auto-updates
total = computed(() => this.selectedSeats().reduce((s, x) => s + x.price, 0));

constructor() {
  effect(() => console.log('seats changed', this.count()));  // side effect, re-runs on change
}

toggle(seat: Seat) {
  this.selectedSeats.update(list =>                          // immutable update
    list.some(s => s.id === seat.id) ? list.filter(s => s.id !== seat.id) : [...list, seat]);
}
```
In the template, call it: `{{ count() }}`.

Signals vs RxJS:

| Use signals for | Use RxJS for |
|---|---|
| UI state: selected seats, filters, flags | Async streams over time: HTTP, WebSocket/SSE, typeahead, debounce |
| Derived values (`computed`) | Cancellation and combining streams (`switchMap`, `combineLatest`) |

Bridge:
```ts
movies = toSignal(this.http.get<Movie[]>('/api/movies'), { initialValue: [] }); // Observable -> Signal
const obs$ = toObservable(this.query);                                           // Signal -> Observable
```

Rule: signals for state, RxJS for events and async flows. `effect` should not be used to set other signals (use `computed`).

---

## 7. Dependency Injection

```ts
@Injectable({ providedIn: 'root' })        // singleton app-wide, tree-shakable
export class MovieService {
  private http = inject(HttpClient);       // inject() works in fields, no constructor needed
  list() { return this.http.get<Movie[]>('/api/movies'); }
}
```
- `providedIn: 'root'` = one instance for the app.
- `providers: [X]` on a component = one instance per component (and its children).
- `InjectionToken` for config values, e.g. `API_BASE_URL`.
- `inject()` also works in functional guards, interceptors and resolvers.

---

## 8. Routing: lazy, functional guards, resolvers

```ts
export const routes: Routes = [
  { path: '', component: HomeComponent },
  { path: 'movies/:id', loadComponent: () => import('./movie/movie.component').then(m => m.MovieComponent) },
  { path: 'booking', canActivate: [authGuard], loadChildren: () => import('./booking/booking.routes').then(m => m.BOOKING_ROUTES) },
];

// functional guard (replaces class CanActivate)
export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.isLoggedIn() ? true : inject(Router).createUrlTree(['/login']);
};
```

`withComponentInputBinding()` lets route params arrive as inputs: `@Input() id!: string;` (no `ActivatedRoute` needed).

---

## 9. HttpClient and functional interceptors

```ts
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const token = inject(AuthService).token();
  return next(token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req);
};

export const idempotencyInterceptor: HttpInterceptorFn = (req, next) =>
  req.method === 'POST' && req.url.includes('/bookings')
    ? next(req.clone({ setHeaders: { 'Idempotency-Key': crypto.randomUUID() } }))   // see HLD: idempotency
    : next(req);

export const errorInterceptor: HttpInterceptorFn = (req, next) =>
  next(req).pipe(catchError(err => { /* map 401 -> login, 409 -> "seat taken", 429 -> "slow down" */ return throwError(() => err); }));
```
Registered with `provideHttpClient(withInterceptors([auth, idempotency, error]))`. Order = order of the array.

Note: the idempotency key must be generated once per user intent, not per retry. In the real project we'll generate it when the user clicks "Pay" and reuse it on retry. We will discuss this in the HLD.

---

## 10. Reactive forms (typed)

```ts
private fb = inject(NonNullableFormBuilder);
form = this.fb.group({
  email: ['', [Validators.required, Validators.email]],
  seats: [1, [Validators.min(1), Validators.max(6)]],
});
// form.value.email is typed as string, not any
```
Custom validator = a function `(c: AbstractControl) => ValidationErrors | null`. Async validators return an Observable.

---

## 11. RxJS you must be fluent in

| Operator | Behaviour | TicketHub use |
|---|---|---|
| `switchMap` | cancel the previous inner call, use the latest | search typeahead, load show on route change |
| `mergeMap` | run all in parallel | fetch many posters |
| `concatMap` | queue, one after another | ordered updates |
| `exhaustMap` | ignore new while one is running | **Pay button: prevents double-click** |
| `debounceTime(300)` | wait for a pause | search box |
| `distinctUntilChanged` | skip equal values | search box |
| `combineLatest` | latest of each | filters + data |
| `catchError`, `retry` | recovery | retry with backoff |
| `takeUntilDestroyed()` | auto-unsubscribe | any subscription in a component |

Typeahead:
```ts
results$ = this.search.valueChanges.pipe(
  debounceTime(300), distinctUntilChanged(),
  switchMap(q => this.movieService.search(q)),
);
```

---

## 12. Change detection and OnPush

Default: after any event or async task (zone.js patches them), Angular checks the whole tree.
`ChangeDetectionStrategy.OnPush`: a component is checked only when an input reference changes, an event fires in it, the async pipe/signal it reads changes, or `markForCheck` is called.

Always use OnPush for list items such as seat, movie card. Signals work well with OnPush. Zoneless Angular is experimental in 17 (just know it exists).

---

## 13. BLOB handling (the topic you listed)

**Upload with progress (poster):**
```ts
upload(movieId: string, file: File) {
  const fd = new FormData();
  fd.append('file', file);
  return this.http.post(`/api/movies/${movieId}/poster`, fd, { reportProgress: true, observe: 'events' });
}
// consumer
.subscribe(e => {
  if (e.type === HttpEventType.UploadProgress) this.pct.set(Math.round(100 * e.loaded / (e.total ?? 1)));
  if (e.type === HttpEventType.Response) this.done.set(true);
});
```
Do not set `Content-Type` manually: the browser sets the multipart boundary.

**Download (ticket PDF):**
```ts
download(bookingId: string) {
  this.http.get(`/api/tickets/${bookingId}`, { responseType: 'blob' }).subscribe(blob => {
    const url = URL.createObjectURL(blob);              // temp in-memory URL for the blob
    const a = document.createElement('a');
    a.href = url; a.download = `ticket-${bookingId}.pdf`; a.click();
    URL.revokeObjectURL(url);                           // free memory (avoid a leak)
  });
}
```

**Preview image before upload:** `URL.createObjectURL(file)` bound to `<img [src]>`. Use `DomSanitizer.bypassSecurityTrustUrl` only if Angular blocks it, and know the XSS risk.

Interview points: Blob vs ArrayBuffer vs File (File extends Blob), `responseType`, memory cleanup, chunked/multipart upload for large files, and pre-signed S3 URLs to upload directly to S3 and skip the backend.

---

## 14. Real-time seat updates (SSE)

```ts
seatEvents(showId: string) {
  return new Observable<SeatEvent>(sub => {
    const es = new EventSource(`/api/shows/${showId}/seat-events`);
    es.onmessage = e => sub.next(JSON.parse(e.data));
    es.onerror = err => sub.error(err);
    return () => es.close();                 // teardown runs on unsubscribe
  });
}
```
SSE = server to client only, auto-reconnect, plain HTTP. WebSocket = bidirectional. For a seat map, SSE is enough.

---

## 15. Testing in one paragraph

Unit: `TestBed.configureTestingModule({ imports: [MovieComponent] })` (standalone goes in `imports`). HTTP: `provideHttpClient()` + `provideHttpClientTesting()` + `HttpTestingController`. E2E: Cypress or Playwright.

---

## 16. NgModule to Angular 17 cheat sheet

| Old | New |
|---|---|
| `declarations` / `imports` in a module | `standalone: true` + `imports` in the component |
| `bootstrapModule(AppModule)` | `bootstrapApplication(App, config)` |
| `RouterModule.forRoot` | `provideRouter` |
| `HttpClientModule` | `provideHttpClient` |
| class `HttpInterceptor` | `HttpInterceptorFn` |
| class `CanActivate` | `CanActivateFn` |
| `*ngIf/*ngFor` | `@if/@for` (+ `track`) |
| `BehaviorSubject` UI state | `signal` |
| `async` pipe | `toSignal` or `async` pipe |
| constructor DI | `inject()` |
| lazy `loadChildren` module | `loadComponent` / `loadChildren` routes |

---

## 17. Interview questions to be able to answer

1. What problem do standalone components solve?
2. Signals vs RxJS vs `BehaviorSubject`: when do you pick which?
3. How does `computed` avoid recomputation?
4. Explain `switchMap` vs `exhaustMap` with a real example.
5. What does OnPush change and why is it faster?
6. How does `@for` `track` help performance?
7. How do you secure routes and attach tokens (guard + interceptor)?
8. How would you upload a 500MB video? (chunking, pre-signed URL, progress)
9. How do you avoid memory leaks? (`takeUntilDestroyed`, `revokeObjectURL`, async pipe/signals)
10. What is the difference between `providedIn: 'root'` and component-level providers?
11. How does lazy loading reduce the initial bundle?
12. What is `@defer` and when would you not use it?

---

## 18. Exercises before Day 1 of building

1. Scaffold `tickethub-ui`, make a `MovieListComponent` loading movies from a hardcoded service with `@for` + `track`.
2. Add a search box with `debounceTime` + `switchMap` (mock the service with `of(...).pipe(delay(300))`).
3. Add a `selectedSeats` signal with `computed` total.
4. Add a functional `authGuard` and a functional `authInterceptor`.
5. Add a file input that previews an image using `createObjectURL`.

If you finish these, you are ready for the TicketHub UI.

---

## 17a. Answers to section 17

1. **Standalone:** removes NgModule boilerplate. Each component lists its own template dependencies, so tree-shaking and lazy loading (`loadComponent`) are simpler.
2. **Signals vs RxJS vs BehaviorSubject:** signal = synchronous UI state plus `computed` (glitch-free, no subscribe/unsubscribe). RxJS = async streams over time (HTTP, SSE, debounce, cancel). `BehaviorSubject` = legacy "state holder"; replace it with a signal, and bridge with `toSignal` / `toObservable`.
3. **`computed`:** lazy and memoized. It tracks the signals it read, caches the result, and recomputes only when one of those changed and someone reads it again.
4. **`switchMap` vs `exhaustMap`:** `switchMap` cancels the old call, so typeahead keeps only the latest query. `exhaustMap` ignores new triggers while one is running, so a double-clicked Pay button sends one payment.
5. **OnPush:** the component is checked only when an input reference changes, an event fires inside it, a signal/async pipe it reads changes, or `markForCheck` is called. This skips whole subtrees, so a 200-seat map re-renders only what changed.
6. **`@for` `track`:** the key lets Angular reuse DOM nodes for the same id and only add, move or remove the changed ones, instead of rebuilding the list.
7. **Secure routes:** a functional `canActivate` guard redirects to `/login` (a `UrlTree`) when there is no session; an `HttpInterceptorFn` adds `Authorization: Bearer`. The real enforcement is on the server (JWT check, ownership check). The guard is only UX.
8. **500MB upload:** do not send it through the backend. Ask the API for a pre-signed S3/MinIO URL, then `PUT` it directly. For large files use multipart/chunked upload (resumable, retry per chunk), and show `reportProgress` progress.
9. **Memory leaks:** `takeUntilDestroyed()`, the `async` pipe or `toSignal` (auto-unsubscribe), `URL.revokeObjectURL`, `EventSource.close()` in the teardown, and removing manual listeners.
10. **`providedIn: 'root'` vs component `providers`:** root = one app-wide singleton, tree-shakable. Component `providers` = a new instance per component instance (and its children), destroyed with it. Use it for per-screen state.
11. **Lazy loading:** route-level `loadComponent`/`loadChildren` splits the code into chunks fetched on navigation, so the first load ships only what the first screen needs.
12. **`@defer`:** lazy-loads part of a template by trigger (`viewport`, `idle`, `interaction`, `timer`, `when`). Do not use it for above-the-fold or LCP content, or for content needed immediately (it causes layout shift and a delayed first paint).

---

## 18a. Solutions to section 18

Run `ng g c movie-list`, `ng g s movie`, `ng g c seat-picker`, `ng g c poster-upload` and `ng g guard auth` (choose `CanActivate`), then paste the code below.

**1. `MovieListComponent` with `@for` + `track`**
```ts
// movie.service.ts
export interface Movie { id: number; title: string; }
@Injectable({ providedIn: 'root' })
export class MovieService {
  private all: Movie[] = [{ id: 1, title: 'Inception' }, { id: 2, title: 'Interstellar' }, { id: 3, title: 'Tenet' }];
  list(): Observable<Movie[]> { return of(this.all).pipe(delay(300)); }
  search(q: string): Observable<Movie[]> {
    return of(this.all.filter(m => m.title.toLowerCase().includes(q.toLowerCase()))).pipe(delay(300));
  }
}

// movie-list.component.ts
@Component({
  selector: 'app-movie-list', standalone: true, imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './movie-list.component.html',
})
export class MovieListComponent {
  private svc = inject(MovieService);
  movies = toSignal(this.svc.list(), { initialValue: [] as Movie[] });
}
```
```html
<!-- movie-list.component.html -->
<ul>
  @for (m of movies(); track m.id) { <li>{{ m.title }}</li> } @empty { <li>No movies</li> }
</ul>
```

**2. Search box with `debounceTime` + `switchMap`** (add to the same component)
```ts
search = new FormControl('', { nonNullable: true });
results = toSignal(
  this.search.valueChanges.pipe(
    debounceTime(300), distinctUntilChanged(),
    switchMap(q => this.svc.search(q)),
  ),
  { initialValue: [] as Movie[] },
);
```
```html
<input [formControl]="search" placeholder="Search movies" />
<ul>@for (m of results(); track m.id) { <li>{{ m.title }}</li> }</ul>
```

**3. `selectedSeats` signal with `computed` total** (`seat-picker.component.ts`)
```ts
export interface Seat { id: string; label: string; price: number; }
export class SeatPickerComponent {
  seats: Seat[] = [{ id: 'A1', label: 'A1', price: 250 }, { id: 'A2', label: 'A2', price: 250 }, { id: 'B1', label: 'B1', price: 400 }];
  selectedSeats = signal<Seat[]>([]);
  count = computed(() => this.selectedSeats().length);
  total = computed(() => this.selectedSeats().reduce((s, x) => s + x.price, 0));
  toggle(seat: Seat) {
    this.selectedSeats.update(l => l.some(s => s.id === seat.id) ? l.filter(s => s.id !== seat.id) : [...l, seat]);
  }
}
```
```html
@for (s of seats; track s.id) { <button (click)="toggle(s)">{{ s.label }}</button> }
<p>{{ count() }} seats, total {{ total() }}</p>
```

**4. Functional `authGuard` + `authInterceptor`**
```ts
// auth.service.ts
@Injectable({ providedIn: 'root' })
export class AuthService {
  token = signal<string | null>(null);
  isLoggedIn = computed(() => !!this.token());
}
// auth.guard.ts
export const authGuard: CanActivateFn = () =>
  inject(AuthService).isLoggedIn() ? true : inject(Router).createUrlTree(['/login']);
// auth.interceptor.ts
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const t = inject(AuthService).token();
  return next(t ? req.clone({ setHeaders: { Authorization: `Bearer ${t}` } }) : req);
};
// app.config.ts  providers
provideHttpClient(withInterceptors([authInterceptor])),
// app.routes.ts
{ path: 'booking', canActivate: [authGuard], component: SeatPickerComponent },
```

**5. Image preview with `createObjectURL`** (`poster-upload.component.ts`)
```ts
export class PosterUploadComponent implements OnDestroy {
  preview = signal<string | null>(null);
  onFile(e: Event) {
    const file = (e.target as HTMLInputElement).files?.[0];
    this.revoke();
    if (file) this.preview.set(URL.createObjectURL(file));
  }
  private revoke() { const p = this.preview(); if (p) URL.revokeObjectURL(p); }
  ngOnDestroy() { this.revoke(); }
}
```
```html
<input type="file" accept="image/*" (change)="onFile($event)" />
@if (preview(); as src) { <img [src]="src" width="200" alt="preview" /> }
```
Angular accepts `blob:` URLs in `[src]` for images, so `DomSanitizer` is not needed here.
