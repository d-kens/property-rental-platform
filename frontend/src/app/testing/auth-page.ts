import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../app.routes';

export class AuthPage {
  readonly http = TestBed.inject(HttpTestingController);
  readonly router = TestBed.inject(Router);

  private constructor(private readonly harness: RouterTestingHarness) {}

  static async open(url: string): Promise<AuthPage> {
    TestBed.configureTestingModule({
      providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
    });
    const page = new AuthPage(await RouterTestingHarness.create(url));
    await page.settle();
    return page;
  }

  get text(): string {
    return this.element.textContent!.replace(/\s+/g, ' ');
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
    const target = [...this.element.querySelectorAll<HTMLElement>('a, button')].find(
      (element) => element.textContent!.trim() === label,
    );
    target!.click();
    await this.settle();
  }

  async respond(url: string, body: object | null, status = 200): Promise<unknown> {
    const request = this.http.expectOne(url);
    request.flush(body, { status, statusText: 'status' });
    await this.settle();
    return request.request.body;
  }

  async settle(): Promise<void> {
    await this.harness.fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    await this.harness.fixture.whenStable();
  }

  private get element(): HTMLElement {
    return this.harness.fixture.nativeElement;
  }
}
