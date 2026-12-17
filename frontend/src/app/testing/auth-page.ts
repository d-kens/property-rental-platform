import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { environment } from '../../environments/environment';
import { routes } from '../app.routes';
import { authInterceptor } from '../core/auth/auth.interceptor';
import { credentialsInterceptor } from '../core/http/credentials.interceptor';
import { SnackbarOutlet } from '../shared/snackbar/snackbar-outlet';

export class AuthPage {
  readonly http = TestBed.inject(HttpTestingController);
  readonly router = TestBed.inject(Router);
  lastAuthorization: string | null = null;

  private constructor(
    private readonly harness: RouterTestingHarness,
    private readonly snackbarFixture: ComponentFixture<SnackbarOutlet>,
  ) {}

  static async open(url: string): Promise<AuthPage> {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([authInterceptor, credentialsInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    const snackbar = TestBed.createComponent(SnackbarOutlet);
    const page = new AuthPage(await RouterTestingHarness.create(url), snackbar);
    await page.settle();
    return page;
  }

  get text(): string {
    return this.element.textContent!.replace(/\s+/g, ' ');
  }

  get success(): string {
    return this.snackbarText('status');
  }

  get failure(): string {
    return this.snackbarText('alert');
  }

  query(selector: string): HTMLElement | null {
    return this.element.querySelector(selector);
  }

  input(id: string): HTMLInputElement {
    return this.element.querySelector<HTMLInputElement>(`#${id}`)!;
  }

  async fill(values: Record<string, string>): Promise<void> {
    for (const [id, value] of Object.entries(values)) {
      this.input(id).value = value;
      this.input(id).dispatchEvent(new Event('input'));
    }
    await this.settle();
  }

  async submit(): Promise<void> {
    this.element.querySelector('form')!.dispatchEvent(new Event('submit'));
    await this.settle();
  }

  async click(label: string): Promise<void> {
    const snackbar: HTMLElement = this.snackbarFixture.nativeElement;
    const target = [this.element, snackbar]
      .flatMap((root) => [...root.querySelectorAll<HTMLElement>('a, button')])
      .find(
        (element) =>
          element.textContent!.trim() === label || element.getAttribute('aria-label') === label,
      );
    target!.click();
    await this.settle();
  }

  async letTimePass(seconds: number): Promise<void> {
    const later = Date.now() + seconds * 1000;
    vi.spyOn(Date, 'now').mockImplementation(() => later);
    await new Promise((resolve) => setTimeout(resolve, 1050));
    await this.settle();
  }

  async respond(path: string, body: object | null, status = 200): Promise<unknown> {
    const request = this.http.expectOne(`${environment.apiUrl}${path}`);
    expect(request.request.withCredentials).toBe(true);
    this.lastAuthorization = request.request.headers.get('Authorization');
    request.flush(body, { status, statusText: 'status' });
    await this.settle();
    return request.request.body;
  }

  async settle(): Promise<void> {
    await this.harness.fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    await this.harness.fixture.whenStable();
  }

  private snackbarText(role: string): string {
    const region = (this.snackbarFixture.nativeElement as HTMLElement).querySelector(
      `[role="${role}"]`,
    )!;
    return region.textContent!.replace(/\s+/g, ' ').trim();
  }

  private get element(): HTMLElement {
    return this.harness.fixture.nativeElement;
  }
}
