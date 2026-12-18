import { ComponentFixture, TestBed } from '@angular/core/testing';

import { TestEnvironmentBanner } from './test-environment-banner';

describe('TestEnvironmentBanner', () => {
  let component: TestEnvironmentBanner;
  let fixture: ComponentFixture<TestEnvironmentBanner>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TestEnvironmentBanner],
    }).compileComponents();

    fixture = TestBed.createComponent(TestEnvironmentBanner);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('warns that this is a test version whose data may be removed', () => {
    const notice = (fixture.nativeElement as HTMLElement).querySelector('[role="status"]');
    expect(notice?.textContent).toContain('Versão de testes');
    expect(notice?.textContent).toContain('Todos os dados podem ser removidos a qualquer momento');
  });

  it('hides the notice when the close button is clicked', async () => {
    const host = fixture.nativeElement as HTMLElement;
    host.querySelector<HTMLButtonElement>('button[aria-label="Fechar aviso de versão de testes"]')!.click();
    await fixture.whenStable();
    expect(host.querySelector('[role="status"]')).toBeNull();
  });

  it('shows the notice again on a new load', () => {
    const fresh = TestBed.createComponent(TestEnvironmentBanner);
    fresh.detectChanges();
    expect((fresh.nativeElement as HTMLElement).querySelector('[role="status"]')).toBeTruthy();
  });
});
