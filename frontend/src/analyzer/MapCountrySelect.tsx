/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { useMemo } from 'react';
import { Select } from '@studio/common/components/ui';
import { regionMapCountries } from '@studio/common/lib/geo';
import { currentLanguage } from '@studio/common/lib/i18n';
import { analyticsTexts as t } from '../i18n/analytics';

/** Every country there are region maps for, named in the user's language and sorted by that name. */
export function mapCountries(language = currentLanguage()): { cc: string; name: string }[] {
  let names: Intl.DisplayNames | null = null;
  try {
    names = new Intl.DisplayNames([language], { type: 'region' });
  } catch {
    names = null;
  }
  return regionMapCountries()
    .map((cc) => ({ cc, name: names?.of(cc) ?? cc }))
    .sort((a, b) => a.name.localeCompare(b.name, language));
}

/** The country a region map shows (CWBA-857), as dashboards have it (CWBA-794). Empty = not chosen yet. */
export function MapCountrySelect({ value, onChange }: { value: string | undefined; onChange: (cc: string | undefined) => void }) {
  const countries = useMemo(() => mapCountries(), []);
  return (
    <Select
      value={value ?? ''}
      onChange={(v) => onChange(v || undefined)}
      options={[{ value: '', label: t('options.mapCountryPick') }, ...countries.map((c) => ({ value: c.cc, label: c.name }))]}
    />
  );
}
