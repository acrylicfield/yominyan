import assert from 'node:assert/strict';
import {test} from 'node:test';
import {JSDOM} from 'jsdom';
import {arrangeInflectionRows, assignRows, fitHeadwords} from '../src/entry-layout.js';

test('fills the first row, then the second, and does not go back to a gap', () => {
    // 100 + 10 + 100 fits into 220 and 150 does not; the last 10 would still fit the first row's gap
    assert.deepEqual(assignRows([100, 100, 150, 10], 10, 220), [0, 0, 1, 1]);
});

test('continues the shorter row with each chip that is left over', () => {
    // the rows are 200 and 180 wide when the chips stop fitting, then 200 and 290, then 310 and 290
    assert.deepEqual(assignRows([200, 180, 100, 100, 10], 10, 200), [0, 1, 1, 0, 1]);
});

test('gives a chip wider than the screen a row of its own while a row is empty', () => {
    assert.deepEqual(assignRows([500, 50, 50], 10, 200), [0, 1, 1]);
    assert.deepEqual(assignRows([50, 500, 50], 10, 200), [0, 1, 0]);
});

/** jsdom has no layout, so every size is given here. */
function createEntry(html, {headwordWidth = 0} = {}) {
    const style = '.headword-term { font-size: 30px; } .inflection-rule-chains { column-gap: 10px; }';
    const {window} = new JSDOM(`<style>${style}</style><div class="entry">${html}</div>`);
    Object.assign(globalThis, {document: window.document, getComputedStyle: window.getComputedStyle});

    const entry = window.document.querySelector('.entry');
    setWidth(entry, 300);
    for (const term of entry.querySelectorAll('.headword-term')) {
        term.getBoundingClientRect = () => ({width: headwordWidth});
    }
    return entry;
}

function setWidth(entry, width) {
    Object.defineProperty(entry, 'clientWidth', {value: width, configurable: true});
    entry.ownerDocument.defaultView.HTMLDivElement.prototype.getBoundingClientRect = () => ({width});
}

/** An entry with one chip of 100 pixels for each name; a chip without a name is hidden, as in Yomitan. */
function createEntryWithChips(names) {
    const chips = names.map((name) => `<li class="inflection-rule-chain">${name}</li>`).join('');
    const entry = createEntry(`<ul class="inflection-rule-chains">${chips}</ul>`);
    for (const chip of entry.querySelectorAll('.inflection-rule-chain')) {
        chip.getClientRects = () => (chip.textContent === '' ? [] : [{}]);
        chip.getBoundingClientRect = () => ({width: 100});
    }
    return entry;
}

function getRows(entry) {
    return [...entry.querySelectorAll('.inflection-rows .inflection-rule-chains')].map((row) => row.textContent);
}

test('shrinks a headword that would run into the audio button', () => {
    const entry = createEntry('<div class="actions"></div><span class="headword-term">w</span>', {headwordWidth: 300});
    entry.querySelector('.actions').getBoundingClientRect = () => ({width: 50});
    fitHeadwords([entry]);

    assert.equal(entry.querySelector('.headword-term').style.fontSize, '25px');
});

test('rebuilds the rows from the original order when the width changes', () => {
    const entry = createEntryWithChips(['a', 'b', 'c', 'd', 'e', 'f', 'g']);
    arrangeInflectionRows([entry]);
    assert.deepEqual(getRows(entry), ['abeg', 'cdf']);

    setWidth(entry, 450);
    arrangeInflectionRows([entry]);
    assert.deepEqual(getRows(entry), ['abcd', 'efg']);

    setWidth(entry, 300);
    arrangeInflectionRows([entry]);
    assert.deepEqual(getRows(entry), ['abeg', 'cdf']);
});

test('leaves an entry without inflections as it is', () => {
    const entry = createEntryWithChips(['']);
    const html = entry.innerHTML;
    arrangeInflectionRows([entry]);

    assert.equal(entry.innerHTML, html);
});

test('fades only the ends that have more chips beyond them', () => {
    const entry = createEntryWithChips(['a', 'b', 'c', 'd', 'e', 'f']);
    let scrollWidth = 320;
    const {prototype} = entry.ownerDocument.defaultView.HTMLDivElement;
    Object.defineProperty(prototype, 'scrollWidth', {get: () => scrollWidth});
    Object.defineProperty(prototype, 'clientWidth', {value: 220});
    arrangeInflectionRows([entry]);

    const scroller = entry.querySelector('.inflection-rows-scroll');
    const getFades = () => [...entry.querySelectorAll('.inflection-fade')].map((fade) => Number(fade.style.opacity));
    const scrollTo = (position) => {
        scroller.scrollLeft = position;
        scroller.dispatchEvent(new entry.ownerDocument.defaultView.Event('scroll'));
    };
    assert.deepEqual(getFades(), [0, 1]);
    scrollTo(16);
    assert.deepEqual(getFades(), [0.5, 1]);
    scrollTo(50);
    assert.deepEqual(getFades(), [1, 1]);
    scrollTo(99.6);
    assert.deepEqual(getFades(), [1, 0]);

    scrollWidth = 220;
    scrollTo(0);
    assert.deepEqual(getFades(), [0, 0]);
});

test('shrinks only a headword wider than the entry', () => {
    const wide = createEntry('<span class="headword-term">w</span>', {headwordWidth: 450});
    fitHeadwords([wide]);
    assert.equal(wide.querySelector('.headword-term').style.fontSize, '20px');

    const narrow = createEntry('<span class="headword-term">n</span>', {headwordWidth: 200});
    fitHeadwords([narrow]);
    assert.equal(narrow.querySelector('.headword-term').style.fontSize, '');
});
