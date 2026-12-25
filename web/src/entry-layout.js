// Adjusts an entry's layout after it is on the page; both functions measure, so they need it laid out.

/**
 * Shrinks each headword that is wider than its entry until it fits on one line. Measures everything
 * before it changes a size, because the browser lays the page out again for a measurement after a change.
 *
 * @param {Element[]} entries
 */
export function fitHeadwords(entries) {
    const terms = entries.flatMap((entry) => [...entry.querySelectorAll('.headword-term')].map((term) => ({entry, term})));
    // measured at the stylesheet's size, also when fitted to another width before
    for (const {term} of terms) { term.style.fontSize = ''; }

    const widths = new Map(entries.map((entry) => [entry, getHeadwordWidth(entry)]));
    const tooWide = [];
    for (const {entry, term} of terms) {
        const available = widths.get(entry);
        const width = term.getBoundingClientRect().width;
        if (width <= available) { continue; }
        tooWide.push({term, fontSize: Number.parseFloat(getComputedStyle(term).fontSize) * available / width});
    }

    for (const {term, fontSize} of tooWide) {
        // rounded down, so the shrunk headword cannot overflow by a fraction of a pixel
        term.style.fontSize = `${Math.floor(fontSize * 100) / 100}px`;
    }
}

/** The width that an entry has for a headword, which the audio button is to the right of. */
function getHeadwordWidth(entry) {
    const contentWidth = getContentWidth(entry);
    // a page that is not on the screen has no width to fit into
    if (contentWidth <= 0) { return Infinity; }
    return contentWidth - (entry.querySelector('.actions')?.getBoundingClientRect().width ?? 0);
}

/**
 * Keeps an entry's inflection chips ("genitive singular", "gen « sg") to at most two lines.
 *
 * Chips that already fit on one or two lines stay as they are. Otherwise they are split, in their
 * original order, into two rows of similar width that scroll sideways together.
 */
export function arrangeInflectionRows(entry) {
    if (getContentWidth(entry) <= 0) { return; }
    for (const list of entry.querySelectorAll('.inflection-rule-chains')) {
        const chains = [...list.children].filter((chain) => chain.getClientRects().length > 0);
        if (countLines(chains) <= 2) { continue; }

        const widths = chains.map((chain) => chain.getBoundingClientRect().width);
        const split = findBalancedSplit(widths);
        const rows = [list.cloneNode(false), list.cloneNode(false)];
        rows[0].append(...chains.slice(0, split));
        rows[1].append(...chains.slice(split));

        const wrap = createDiv('inflection-rows-wrap', rows);
        const scroll = createDiv('inflection-rows-scroll', [wrap]);
        const fades = [createDiv('inflection-fade start', []), createDiv('inflection-fade end', [])];
        list.replaceWith(createDiv('inflection-rows', [scroll, ...fades]));
    }
}

function getContentWidth(element) {
    const style = getComputedStyle(element);
    return element.clientWidth - Number.parseFloat(style.paddingLeft) - Number.parseFloat(style.paddingRight);
}

function countLines(chains) {
    return new Set(chains.map((chain) => chain.offsetTop)).size;
}

/** The number of chips in the first row that makes both rows closest in width. */
export function findBalancedSplit(widths) {
    const total = widths.reduce((sum, width) => sum + width, 0);
    let best = 1;
    let bestDifference = Infinity;
    let first = 0;
    for (let split = 1; split < widths.length; split++) {
        first += widths[split - 1];
        const difference = Math.abs(total - 2 * first);
        if (difference < bestDifference) {
            best = split;
            bestDifference = difference;
        }
    }
    return best;
}

function createDiv(className, children) {
    const div = document.createElement('div');
    div.className = className;
    div.append(...children);
    return div;
}
