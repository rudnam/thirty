import { t, useLanguage } from '../i18n';
import { languages, pickedLanguage, setLanguage, type Language } from '../language';

/** Picks the app's language, or follows the device's (the empty choice). */
export function LanguagePicker() {
  useLanguage();
  return (
    <span className="select-wrap">
      <select
        className="language"
        aria-label={t('Language')}
        value={pickedLanguage() ?? ''}
        onChange={(e) => setLanguage((e.target.value || null) as Language | null)}
      >
        <option value="">{t('Auto')}</option>
        {languages.map((l) => (
          <option key={l.code} value={l.code} lang={l.code}>
            {l.name}
          </option>
        ))}
      </select>
      <svg className="select-chevron" viewBox="0 0 16 16" aria-hidden="true">
        <path d="M4.5 6.5l3.5 3.5l3.5-3.5" />
      </svg>
    </span>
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
