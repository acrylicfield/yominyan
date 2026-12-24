import assert from 'node:assert/strict';
import {test} from 'node:test';
import {JSDOM} from 'jsdom';
import {fitHeadwords} from '../src/entry-layout.js';

/** jsdom has no layout, so every size is given here. */
function createEntry(html, {headwordWidth}) {
    const {window} = new JSDOM(`<style>.headword-term { font-size: 30px; }</style><div class="entry">${html}</div>`);
    Object.assign(globalThis, {document: window.document, getComputedStyle: window.getComputedStyle});

    const entry = window.document.querySelector('.entry');
    Object.defineProperty(entry, 'clientWidth', {value: 300});
    for (const term of entry.querySelectorAll('.headword-term')) {
        term.getBoundingClientRect = () => ({width: headwordWidth});
    }
    return entry;
}

test('shrinks only a headword wider than the entry', () => {
    const wide = createEntry('<span class="headword-term">w</span>', {headwordWidth: 450});
    fitHeadwords(wide);
    assert.equal(wide.querySelector('.headword-term').style.fontSize, '20px');

    const narrow = createEntry('<span class="headword-term">n</span>', {headwordWidth: 200});
    fitHeadwords(narrow);
    assert.equal(narrow.querySelector('.headword-term').style.fontSize, '');
});
