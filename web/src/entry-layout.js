// Adjusts an entry's layout after it is on the page, because fitting headwords and inflections measures them.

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

/** How far the chips scroll while a fade appears or disappears, in pixels. */
const FADE_DISTANCE = 32;

/** The chips of each `.inflection-rows` in their original order, which its two rows don't show. */
const originalChips = new WeakMap();

/**
 * Puts the inflection chips ("genitive singular", "gen « sg") of entries into at most two rows, which
 * scroll sideways together when they are wider than the entry. Call it again when the width changes.
 *
 * @param {Element[]} entries
 */
export function arrangeInflectionRows(entries) {
    // a page that is not on the screen has no width to fill
    const visibleEntries = entries.filter((entry) => getContentWidth(entry) > 0);
    for (const entry of visibleEntries) { wrapInflections(entry); }

    // measures all lists before it moves a chip, as fitHeadwords does
    const lists = visibleEntries.flatMap((entry) => [...entry.querySelectorAll('.inflection-rows')]);
    const arrangements = lists.map((list) => {
        const chips = originalChips.get(list);
        const rows = list.querySelectorAll('.inflection-rule-chains');
        const widths = chips.map((chip) => chip.getBoundingClientRect().width);
        const gap = Number.parseFloat(getComputedStyle(rows[0]).columnGap);
        return {chips, rows, chipRows: assignRows(widths, gap, list.getBoundingClientRect().width)};
    });

    for (const {chips, rows, chipRows} of arrangements) {
        for (const [i, row] of rows.entries()) {
            row.replaceChildren(...chips.filter((_, chip) => chipRows[chip] === i));
        }
    }
    for (const list of lists) { updateFades(list); }
}

/** Replaces an entry's list of inflections with two rows inside a scroller, and a fade at either end. */
function wrapInflections(entry) {
    for (const list of entry.querySelectorAll('.inflection-rule-chains')) {
        // most entries have only an empty chip, which is hidden
        const chips = [...list.children].filter((chip) => chip.getClientRects().length > 0);
        const isWrapped = list.closest('.inflection-rows') !== null;
        if (isWrapped || chips.length === 0) { continue; }

        const wrapper = createDiv('inflection-rows', []);
        list.replaceWith(wrapper);
        const scroller = createDiv('inflection-rows-scroll', [list, list.cloneNode(false)]);
        scroller.addEventListener('scroll', () => { updateFades(wrapper); }, {passive: true});
        wrapper.append(scroller, createDiv('inflection-fade start', []), createDiv('inflection-fade end', []));
        originalChips.set(wrapper, chips);
    }
}

/**
 * Assigns chips to two rows, in order: the first row until a chip does not fit, then the second. Each
 * chip after that goes to the row that is shorter at that point, and continues off screen.
 *
 * @returns {number[]} the row of each chip, 0 or 1
 */
export function assignRows(chipWidths, gap, availableWidth) {
    const rowWidths = [0, 0];
    let fillingRow = 0;
    return chipWidths.map((chipWidth) => {
        const fits = (row) => rowWidths[row] === 0 || rowWidths[row] + gap + chipWidth <= availableWidth;
        while (fillingRow < 2 && !fits(fillingRow)) { fillingRow++; }

        const shorterRow = rowWidths[0] <= rowWidths[1] ? 0 : 1;
        const row = fillingRow < 2 ? fillingRow : shorterRow;
        rowWidths[row] += (rowWidths[row] === 0 ? 0 : gap) + chipWidth;
        return row;
    });
}

/** Shows a fade at each end that has more chips beyond it. */
function updateFades(list) {
    const {scrollLeft, scrollWidth, clientWidth} = list.querySelector('.inflection-rows-scroll');
    const hiddenAtEnd = scrollWidth - clientWidth - scrollLeft;
    list.querySelector('.inflection-fade.start').style.opacity = getFadeOpacity(scrollLeft);
    list.querySelector('.inflection-fade.end').style.opacity = getFadeOpacity(hiddenAtEnd);
}

function getFadeOpacity(hiddenWidth) {
    // the browser rounds the widths, so less than a pixel can remain at the very end
    if (hiddenWidth < 1) { return 0; }
    return Math.min(hiddenWidth / FADE_DISTANCE, 1);
}

function getContentWidth(element) {
    const style = getComputedStyle(element);
    return element.clientWidth - Number.parseFloat(style.paddingLeft) - Number.parseFloat(style.paddingRight);
}

function createDiv(className, children) {
    const div = document.createElement('div');
    div.className = className;
    div.append(...children);
    return div;
}
