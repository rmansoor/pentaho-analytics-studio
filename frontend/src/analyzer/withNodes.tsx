/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { Fragment, type ReactNode } from 'react';

const MARK = '\u0000';

/**
 * A translated text with elements in it (CWBA-54): `make` builds the text with each element's placeholder set to a
 * marker, which is then replaced by the element, so each language can put the elements where its word order needs them.
 */
export function withNodes(make: (values: Record<string, string>) => string, nodes: Record<string, ReactNode>): ReactNode {
  const marks = Object.fromEntries(Object.keys(nodes).map((k) => [k, `${MARK}${k}${MARK}`]));
  const parts = make(marks).split(MARK);
  // odd parts are element names
  return <>{parts.map((p, i) => <Fragment key={i}>{i % 2 ? nodes[p] ?? p : p}</Fragment>)}</>;
}
