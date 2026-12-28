/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { afterEach, describe, expect, it } from 'vitest';
import { missingTexts, placeholderMismatches, pseudo, resetLanguage, type Catalog } from '@studio/common/lib/i18n';
import { analyticsTexts } from './analytics';
import * as de from './de/analytics';
import * as es from './es/analytics';
import * as fr from './fr/analytics';
import * as zhCN from './zh-CN/analytics';

/* CWBA-54: every Analytics Studio text in every language, with the English one's placeholders. */

const LANGUAGES = ['de', 'es', 'fr', 'zh-CN'];
const t = analyticsTexts;

afterEach(() => resetLanguage('en'));

describe('Analytics Studio texts (CWBA-54)', () => {
  for (const language of LANGUAGES) {
    it(`has every text in ${language}, with the same placeholders`, () => {
      const other = t.others[language] as Catalog | undefined;
      expect(other).toBeDefined();
      expect(missingTexts(t.en, other!)).toEqual([]);
      expect(placeholderMismatches(t.en, other!)).toEqual([]);
    });
  }

  it('marks every machine translation as not reviewed', () => {
    for (const f of [de, es, fr, zhCN]) expect(f.reviewed).toBe(false);
  });

  it('uses typographic apostrophes in translations', () => {
    const leaves = (c: Catalog): string[] => Object.values(c).flatMap((v) => (typeof v === 'string' ? [v] : leaves(v)));
    for (const language of LANGUAGES) expect(leaves(t.others[language]!).filter((s) => s.includes("'"))).toEqual([]);
  });

  it('shows the pseudo-locale made from English', () => {
    resetLanguage('qps');
    expect(t('toolbar.refresh')).toBe(pseudo('Refresh'));
    expect(t('memberMenu.keepOnly', { member: 'EMEA' })).toBe(pseudo('Keep only {member}').replace('{member}', 'EMEA'));
    expect(t('filter.values', { count: 2 })).toContain('2');
  });

  it('switches language at once, and falls back to English for languages without texts', () => {
    resetLanguage('de-DE');
    expect(t('toolbar.refresh')).toBe('Aktualisieren');
    expect(t('status.size', { rows: 1, columns: 3 })).toBe('1 Zeile × 3 Spalten');
    resetLanguage('zh_CN');
    expect(t('drill.rows', { count: 1200 })).toBe('1,200 行');
    resetLanguage('ja');
    expect(t('toolbar.refresh')).toBe('Refresh');
  });

  it('counts with plurals in English', () => {
    expect(t('link.ignored', { count: 1 })).toBe("A value in the link didn't match this analysis and was ignored");
    expect(t('link.ignored', { count: 2 })).toBe("2 values in the link didn't match this analysis and were ignored");
    expect(t('status.size', { rows: 1, columns: 1200 })).toBe('1 row × 1,200 columns');
  });
});
