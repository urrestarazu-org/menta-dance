// Representative journeys from docs/ACCESSIBILITY.md, scanned with axe-core.
// Requires the stack running with the `demo` profile (public seed data only).
import { expect, test } from '@playwright/test';
import { expectNoBlockingViolations } from './axe.js';

// Demo student from the public seed data (docs/26-LOCAL-DEV-SETUP-HOWTO.md).
// These are documented demo-profile defaults, not real credentials.
const DEMO_STUDENT = { email: 'alumno@menta.dance', password: 'Alumno123!' };

async function scan(page, path, name) {
  await page.goto(path);
  await expect(page.locator('main')).toBeVisible();
  await expectNoBlockingViolations(page, name);
}

// First link on a page whose href matches the pattern (demo ids are generated).
async function firstHref(page, pattern) {
  const hrefs = await page.locator('a[href]').evaluateAll(
    (links) => links.map((a) => a.getAttribute('href')),
  );
  const found = hrefs.find((href) => pattern.test(href));
  expect(found, `no link matching ${pattern} (is the demo profile active?)`).toBeTruthy();
  return found;
}

test.describe('public pages', () => {
  test('home', async ({ page }) => {
    await scan(page, '/', 'home');
  });

  test('classes catalog', async ({ page }) => {
    await scan(page, '/classes', 'classes');
  });

  test('class detail', async ({ page }) => {
    await page.goto('/classes');
    await scan(page, await firstHref(page, /^\/classes\/[^/]+$/), 'class detail');
  });

  test('course detail', async ({ page }) => {
    await page.goto('/');
    await scan(page, await firstHref(page, /^\/courses\/[^/]+$/), 'course detail');
  });

  test('plans', async ({ page }) => {
    await scan(page, '/plans', 'plans');
  });

  test('not found', async ({ page }) => {
    const response = await page.goto('/classes/not-a-uuid');
    expect(response.status()).toBe(404);
    await expect(page.locator('main')).toBeVisible();
    await expectNoBlockingViolations(page, 'not found');
  });
});

test.describe('authentication pages', () => {
  test('login', async ({ page }) => {
    await scan(page, '/login', 'login');
  });

  test('login error state', async ({ page }) => {
    await page.goto('/login');
    // Unknown account on purpose: never lock or rate-limit a real demo user.
    await page.getByLabel('Email', { exact: true }).fill('no-such-user@example.invalid');
    await page.getByLabel('Contraseña', { exact: true }).fill('Wrong-password-1');
    // Reveal the password before submitting: the re-rendered page must show it hidden again (#935).
    await page.getByRole('button', { name: 'Mostrar contraseña' }).click();
    await expect(page.getByLabel('Contraseña', { exact: true })).toHaveAttribute('type', 'text');
    await page.getByRole('button', { name: 'Iniciar Sesión' }).click();
    await expect(page.getByRole('alert')).toBeVisible();
    await expect(page.getByLabel('Contraseña', { exact: true })).toHaveAttribute('type', 'password');
    await expect(page.getByLabel('Contraseña', { exact: true })).toHaveValue('');
    await expectNoBlockingViolations(page, 'login error');
  });

  test('login password toggle works with the keyboard and keeps focus on the button', async ({ page }) => {
    await page.goto('/login');
    const password = page.getByLabel('Contraseña', { exact: true });
    const toggle = page.getByRole('button', { name: 'Mostrar contraseña' });
    // Fake value: nothing is submitted in this test.
    await password.fill('Fake-password-1');
    await expect(password).toHaveAttribute('type', 'password');
    await expect(password).toHaveAttribute('autocomplete', 'current-password');

    await toggle.focus();
    await page.keyboard.press('Enter');
    await expect(password).toHaveAttribute('type', 'text');
    await expect(password).toHaveValue('Fake-password-1');
    // The name flips with the state, focus stays on the button and the state goes to the status region.
    const hide = page.getByRole('button', { name: 'Ocultar contraseña' });
    await expect(hide).toBeFocused();
    await expect(page.getByRole('status').filter({ hasText: 'Contraseña visible' })).toHaveCount(1);
    await expectNoBlockingViolations(page, 'login password visible');

    await page.keyboard.press('Space');
    await expect(password).toHaveAttribute('type', 'password');
    await expect(page.getByRole('button', { name: 'Mostrar contraseña' })).toBeFocused();
    await expect(page.getByRole('status').filter({ hasText: 'Contraseña oculta' })).toHaveCount(1);
  });

  test('login password toggle is not offered without JavaScript', async ({ browser, baseURL }) => {
    const context = await browser.newContext({ baseURL, javaScriptEnabled: false });
    const page = await context.newPage();
    await page.goto('/login');
    await expect(page.getByLabel('Contraseña', { exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: /contraseña/i })).toHaveCount(0);
    await context.close();
  });

  test('register', async ({ page }) => {
    await scan(page, '/registro', 'register');
  });

  test('register validation errors', async ({ page }) => {
    await page.goto('/registro');
    // Fake personal data: only the email, birth date and password are wrong on purpose.
    await page.getByLabel('Nombre', { exact: true }).fill('Ana');
    await page.getByLabel('Apellido', { exact: true }).fill('Prueba');
    await page.getByLabel('Email', { exact: true }).fill('not-an-email');
    await page.getByLabel('Teléfono', { exact: true }).fill('+54 9 11 0000 0000');
    await page.getByLabel('Fecha de nacimiento (opcional)', { exact: true }).fill('2999-01-01');
    await page.getByLabel('Contraseña', { exact: true }).fill('short');
    await page.getByRole('button', { name: 'Crear cuenta' }).click();
    await expect(page.locator('[aria-invalid="true"]').first()).toBeVisible();
    // The birth date keeps its format hint and gains the error in the same description (WCAG 3.3.1, 1.3.1).
    await expect(page.locator('#birthDate[aria-invalid="true"]')).toHaveAttribute('aria-describedby', 'birthDate-help');
    await expect(page.locator('#birthDate-help')).toContainText('AAAA-MM-DD');
    await expectNoBlockingViolations(page, 'register errors');
  });

  test('register error summary takes focus and its links reach each field', async ({ page }) => {
    await page.goto('/registro');
    // Fake data: the email and the password are wrong on purpose (WCAG 3.3.1, 3.3.3).
    await page.getByLabel('Nombre', { exact: true }).fill('Ana');
    await page.getByLabel('Apellido', { exact: true }).fill('Prueba');
    await page.getByLabel('Email', { exact: true }).fill('not-an-email');
    await page.getByLabel('Teléfono', { exact: true }).fill('+54 9 11 0000 0000');
    await page.getByLabel('Contraseña', { exact: true }).fill('short');
    await page.getByRole('button', { name: 'Crear cuenta' }).click();

    const summary = page.locator('[data-error-summary]');
    await expect(summary).toBeVisible();
    await expect(summary.getByRole('heading', { level: 2 })).toHaveText(/^Hay \d+ errores? en el formulario$/);
    // The script moved focus to the summary on load.
    await expect.poll(() => page.evaluate(
      () => document.activeElement && document.activeElement.hasAttribute('data-error-summary'),
    )).toBe(true);
    await expectNoBlockingViolations(page, 'register error summary');

    // Each link moves focus to the input it names.
    const links = summary.getByRole('link');
    const targets = await links.evaluateAll((anchors) => anchors.map((a) => a.getAttribute('href').slice(1)));
    expect(targets).toContain('email');
    for (let i = 0; i < targets.length; i += 1) {
      await links.nth(i).click();
      await expect(page.locator(`#${targets[i]}`)).toBeFocused();
    }
  });

  test('register keeps its input purposes', async ({ page }) => {
    await page.goto('/registro');
    // WCAG 1.3.5: personal-data fields declare what they collect.
    await expect(page.getByLabel('Nombre', { exact: true })).toHaveAttribute('autocomplete', 'given-name');
    await expect(page.getByLabel('Apellido', { exact: true })).toHaveAttribute('autocomplete', 'family-name');
    await expect(page.getByLabel('Teléfono', { exact: true })).toHaveAttribute('autocomplete', 'tel');
    await expect(page.getByLabel('Fecha de nacimiento (opcional)', { exact: true })).toHaveAttribute('autocomplete', 'bday');
    await expectNoBlockingViolations(page, 'register purposes');
  });

  test('password recovery', async ({ page }) => {
    await scan(page, '/recuperar-contrasena', 'password recovery');
  });

  test('resend activation', async ({ page }) => {
    await scan(page, '/reenviar-activacion', 'resend activation');
  });
});

// Legal and contact pages (#650): static text inside the shared layout.
test.describe('legal pages', () => {
  const LEGAL_PAGES = [
    ['/terminos-condiciones', 'terms'],
    ['/politica-privacidad', 'privacy policy'],
    ['/politica-cookies', 'cookies policy'],
    ['/politica-devolucion', 'refund policy'],
    ['/propiedad-intelectual', 'intellectual property'],
    ['/accesibilidad', 'accessibility statement'],
    ['/contacto', 'contact'],
  ];

  for (const [path, name] of LEGAL_PAGES) {
    test(name, async ({ page }) => {
      await scan(page, path, name);
    });
  }
});

test.describe('signed-in student', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/login');
    await page.getByLabel('Email', { exact: true }).fill(DEMO_STUDENT.email);
    await page.getByLabel('Contraseña', { exact: true }).fill(DEMO_STUDENT.password);
    await page.getByRole('button', { name: 'Iniciar Sesión' }).click();
    await expect(page).toHaveURL(/\/dashboard$/);
  });

  test('dashboard', async ({ page }) => {
    await expect(page.locator('main')).toBeVisible();
    await expectNoBlockingViolations(page, 'dashboard');
  });

  // Upcoming classes and monthly attendance (#366); the demo data may leave either section empty.
  test('my classes', async ({ page }) => {
    await scan(page, '/mis-clases', 'my classes');
  });

  test('lesson', async ({ page }) => {
    await page.goto('/');
    await page.goto(await firstHref(page, /^\/courses\/[^/]+$/));
    await page.goto(await firstHref(page, /^\/courses\/[^/]+\/lessons\/[^/]+$/));
    await expect(page.locator('main h1')).toBeVisible();
    await expectNoBlockingViolations(page, 'lesson');
  });
});
