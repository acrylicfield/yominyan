import assert from 'node:assert/strict';
import {test} from 'node:test';
import {JSDOM} from 'jsdom';
import {arrangeInflectionRows, findBalancedSplit, fitHeadwords} from '../src/entry-layout.js';

test('splits chips into two rows of similar width', () => {
    // 100 + 40 | 60 + 80 is the closest pair of sums: 140 against 140
    assert.equal(findBalancedSplit([100, 40, 60, 80]), 2);
});

test('keeps at least one chip in each row', () => {
    assert.equal(findBalancedSplit([500, 10, 10]), 1);
    assert.equal(findBalancedSplit([10, 10, 500]), 2);
});

/** jsdom has no layout, so every size is given here. */
function createEntry(html, {chipLines = [], headwordWidth = 0}) {
    const {window} = new JSDOM(`<style>.headword-term { font-size: 30px; }</style><div class="entry">${html}</div>`);
    Object.assign(globalThis, {document: window.document, getComputedStyle: window.getComputedStyle});

    const entry = window.document.querySelector('.entry');
    Object.defineProperty(entry, 'clientWidth', {value: 300});
    for (const [i, chip] of [...entry.querySelectorAll('.inflection-rule-chain')].entries()) {
        Object.defineProperty(chip, 'offsetTop', {value: chipLines[i] * 20});
        chip.getClientRects = () => [{}];
        chip.getBoundingClientRect = () => ({width: 100});
    }
    for (const term of entry.querySelectorAll('.headword-term')) {
        term.getBoundingClientRect = () => ({width: headwordWidth});
    }
    return entry;
}

const CHIPS = `<ul class="inflection-rule-chains">${['a', 'b', 'c', 'd', 'e', 'f'].map((name) => `<li class="inflection-rule-chain">${name}</li>`).join('')}</ul>`;

test('shrinks a headword that would run into the audio button', () => {
    const entry = createEntry('<div class="actions"></div><span class="headword-term">w</span>', {headwordWidth: 300});
    entry.querySelector('.actions').getBoundingClientRect = () => ({width: 50});
    fitHeadwords([entry]);

    assert.equal(entry.querySelector('.headword-term').style.fontSize, '25px');
});

test('moves chips that need more than two lines into two rows, in order', () => {
    const entry = createEntry(CHIPS, {chipLines: [0, 0, 1, 1, 2, 2]});
    arrangeInflectionRows(entry);

    const rows = [...entry.querySelectorAll('.inflection-rows .inflection-rule-chains')];
    assert.deepEqual(rows.map((row) => row.textContent), ['abc', 'def']);
});

test('leaves chips that fit on two lines', () => {
    const entry = createEntry(CHIPS, {chipLines: [0, 0, 0, 1, 1, 1]});
    arrangeInflectionRows(entry);

    assert.equal(entry.querySelector('.inflection-rows'), null);
});

test('shrinks only a headword wider than the entry', () => {
    const wide = createEntry('<span class="headword-term">w</span>', {headwordWidth: 450});
    fitHeadwords([wide]);
    assert.equal(wide.querySelector('.headword-term').style.fontSize, '20px');

    const narrow = createEntry('<span class="headword-term">n</span>', {headwordWidth: 200});
    fitHeadwords([narrow]);
    assert.equal(narrow.querySelector('.headword-term').style.fontSize, '');
});
