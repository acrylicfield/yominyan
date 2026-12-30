/** How long a second tap on a word may take to count as a double tap, in milliseconds. */
const DOUBLE_TAP_TIME = 300;

/**
 * A word that can be copied: the large text of a headword or of a kanji entry, or the small
 * reading above a headword.
 *
 * @typedef {{term: Element, isReading: boolean}} Word
 */

/** Copies a headword on a double tap, and looks up a Chinese character of it on a single one. */
export class HeadwordTaps {
    /**
     * @param {(text: string) => void} copy
     * @param {(character: string) => void} lookUp
     */
    constructor(copy, lookUp) {
        this._copy = copy;
        this._lookUp = lookUp;
        /** @type {?{word: Word, timer: number}} the tap that a second one would make a double tap */
        this._firstTap = null;

        document.addEventListener('click', ({target}) => { this._onTap(target); });
        document.addEventListener('mousedown', (event) => {
            // a double click with a mouse would select the word
            if (event.detail > 1 && findWord(event.target) !== null) { event.preventDefault(); }
        });
    }

    /** Forgets a tap whose lookup still waits for a second tap. */
    cancel() {
        clearTimeout(this._firstTap?.timer);
        this._firstTap = null;
    }

    /** @param {Element} target */
    _onTap(target) {
        const word = findWord(target);
        const previous = this._firstTap?.word;
        this.cancel();
        if (word === null) { return; }

        if (word.term === previous?.term && word.isReading === previous.isReading) {
            this._copy(getText(word));
            flash(word);
            return;
        }

        const character = target.closest('.headword-kanji-link')?.textContent;
        const timer = setTimeout(() => {
            this._firstTap = null;
            if (character) { this._lookUp(character); }
        }, DOUBLE_TAP_TIME);
        this._firstTap = {word, timer};
    }
}

/** @returns {?Word} */
function findWord(target) {
    const term = target.closest('.headword-term, .kanji-glyph');
    return term === null ? null : {term, isReading: target.closest('rt') !== null};
}

function getText({term, isReading}) {
    // the page shows a Japanese reading only above the kanji, but Yomitan adds all of it, hidden
    if (isReading) { return term.closest('.headword').querySelector('.headword-reading').textContent; }
    return getLargeTextNodes(term).map(({data}) => data).join('');
}

/** Lights up the word's background, which then fades out (page.css). */
function flash({term, isReading}) {
    for (const previous of document.querySelectorAll('.copy-flash')) { previous.remove(); }

    const readings = [...term.querySelectorAll('rt')].map(({firstChild}) => [firstChild]);
    const areas = (isReading ? readings : [getLargeTextNodes(term)]).map(measure);

    const container = term.parentElement;
    const origin = container.getBoundingClientRect();
    container.append(...areas.map(({left, top, right, bottom}) => {
        const area = document.createElement('div');
        area.className = 'copy-flash';
        area.style.left = `${left - origin.left}px`;
        area.style.top = `${top - origin.top}px`;
        area.style.width = `${right - left}px`;
        area.style.height = `${bottom - top}px`;
        area.addEventListener('animationend', () => { area.remove(); });
        return area;
    }));
}

/** The text of the word itself, without the small readings above it. */
function getLargeTextNodes(term) {
    const walker = document.createTreeWalker(term, NodeFilter.SHOW_TEXT);
    const nodes = [];
    while (walker.nextNode()) { nodes.push(walker.currentNode); }
    return nodes.filter((node) => node.parentElement.closest('rt') === null);
}

/** The area that the texts cover together. Their elements can be wider than the texts. */
function measure(textNodes) {
    const rects = textNodes.map((node) => {
        const range = document.createRange();
        range.selectNodeContents(node);
        return range.getBoundingClientRect();
    });
    return {
        left: Math.min(...rects.map((rect) => rect.left)),
        top: Math.min(...rects.map((rect) => rect.top)),
        right: Math.max(...rects.map((rect) => rect.right)),
        bottom: Math.max(...rects.map((rect) => rect.bottom)),
    };
}
