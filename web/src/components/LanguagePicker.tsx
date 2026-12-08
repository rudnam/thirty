import { t, useLanguage } from '../i18n';
import { languages, pickedLanguage, setLanguage, type Language } from '../language';

/** Picks the app's language, or follows the device's (the null choice). */
export function LanguagePicker() {
  useLanguage();
  const picked = pickedLanguage();
  const choices: { value: Language | null; label: string; lang?: Language }[] = [
    { value: null, label: t('Auto') },
    ...languages.map((l) => ({ value: l.code, label: l.name, lang: l.code })),
  ];
  return (
    <div className="segmented" role="radiogroup" aria-label={t('Language')}>
      {choices.map((c) => (
        <button
          key={c.value ?? 'auto'}
          type="button"
          role="radio"
          lang={c.lang}
          aria-checked={picked === c.value}
          onClick={() => setLanguage(c.value)}
        >
          {c.label}
        </button>
      ))}
    </div>
  );
}

/**
 * Before signing in: the two languages by name, the one in use in ink.
 * Plainer than a menu that says "Auto"; following the device stays a
 * choice in Settings.
 */
export function LanguageSwitch() {
  const current = useLanguage();
  return (
    <div className="language-switch" role="group" aria-label={t('Language')}>
      {languages.map((l) => (
        <button
          key={l.code}
          type="button"
          lang={l.code}
          aria-pressed={l.code === current}
          onClick={() => setLanguage(l.code)}
        >
          {l.name}
        </button>
      ))}
    </div>
  );
}
