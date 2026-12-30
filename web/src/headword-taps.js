/** How far the flash of a small text reaches beyond it, so its round corners don't cut off letters. */
const SMALL_FLASH_PADDING = 4;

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
    return getTextNodes(term, false).map(({data}) => data).join('');
}

/** Lights up the word's background, which then fades out (page.css). */
function flash(word) {
    for (const previous of document.querySelectorAll('.copy-flash')) { previous.remove(); }

    const areas = getFlashAreas(word);
    const container = word.term.parentElement;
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

/** The areas to light up: one for a large word, one for each part of a small one. */
function getFlashAreas({term, isReading}) {
    // its text is taller than its line, and would reach over the tags below
    if (term.matches('.kanji-glyph')) { return [term.getBoundingClientRect()]; }

    const texts = measureTexts(term, isReading);
    if (isReading) {
        return texts.map(({left, right, ...area}) => ({...area, left: left - SMALL_FLASH_PADDING, right: right + SMALL_FLASH_PADDING}));
    }
    return [{
        left: Math.min(...texts.map(({left}) => left)),
        top: Math.min(...texts.map(({top}) => top)),
        right: Math.max(...texts.map(({right}) => right)),
        bottom: Math.max(...texts.map(({bottom}) => bottom)),
    }];
}

/**
 * Measures where the texts of a headword are. The browser counts the space beside the shorter one of
 * a large and a small text as part of it, unless the text has a box of its own. Such boxes would
 * move the texts up or down, so only a hidden copy of the headword gets them.
 */
function measureTexts(term, isReading) {
    const container = term.parentElement;
    const copy = term.cloneNode(true);
    copy.classList.add('headword-copy');
    copy.style.left = `${term.getBoundingClientRect().left - container.getBoundingClientRect().left}px`;
    boxTexts(copy);
    container.append(copy);

    const copiedTexts = getTextNodes(copy, isReading);
    const areas = getTextNodes(term, isReading).map((text, i) => {
        const {top, bottom} = getTextRect(text);
        const {left, right} = getTextRect(copiedTexts[i]);
        return {left, top, right, bottom};
    });
    copy.remove();
    return areas;
}

/** Puts each large and each small text of the headword into a box as wide as its letters. */
function boxTexts(term) {
    for (const reading of term.querySelectorAll('rt')) {
        const largeText = [...reading.parentElement.childNodes].filter((node) => node !== reading);
        reading.before(createTextBox(largeText));
        reading.append(createTextBox(reading.childNodes));
    }
}

function createTextBox(nodes) {
    const box = document.createElement('span');
    box.className = 'headword-text-box';
    box.append(...nodes);
    return box;
}

/** The texts of the small readings, or those of the large word below them. */
function getTextNodes(term, isReading) {
    const walker = document.createTreeWalker(term, NodeFilter.SHOW_TEXT);
    const nodes = [];
    while (walker.nextNode()) { nodes.push(walker.currentNode); }
    return nodes.filter((node) => (node.parentElement.closest('rt') !== null) === isReading);
}

function getTextRect(text) {
    const range = document.createRange();
    range.selectNodeContents(text);
    return range.getBoundingClientRect();
}
