/**
 * Guesses which word a text was before text recognition misread it or a typo changed it. Yominyan
 * asks its dictionaries which of the guesses exist.
 */

/** What a change costs; the cheapest existing word is the best guess. */
const COST = {accent: 0.1, homoglyph: 0.1, hyphenation: 0.2, lookalike: 0.5, edge: 0.8, letter: 1, substitution: 1.2};

/** Most guesses for one word, so that long words stay fast. */
const MAX_GUESSES = 3000;

/** Shorter words turn into too many unrelated ones when any letter may change. */
const MIN_LENGTH_FOR_ANY_LETTER = 4;

/** Plain letters and what they look like with an accent, which is easily lost or misplaced. */
const LATIN_ACCENTS = readChanges(COST.accent, 'aá aä cč dď eé ií lĺ lľ nň oó oô rŕ sš tť uú yý zž');

/** Letters of two alphabets that look the same. */
const HOMOGLYPHS = 'aа cс eе oо pр xх yу kк mм tт hн bв bь uи nп rг';

const LATIN_LOOKALIKES = readChanges(COST.lookalike, 'm-rn d-cl w-vv h-li u-ii o-0 l-1 i-1 l-i l-| i-| l-! s-5 b-8 b-6 g-9 z-2 c-e e-o u-v u-n n-h h-b f-t t-l i-j g-q');

const CYRILLIC_LOOKALIKES = readChanges(COST.lookalike, 'и-н и-п и-й н-п л-п к-н ш-щ ц-щ ь-ъ ь-ы ы-ьі ы-ьl о-0 о-с е-с е-ё з-3 з-э б-6 в-б ч-4 г-т ю-о х-ж д-л');

const JAPANESE_LOOKALIKES = readChanges(COST.lookalike, 'カ力 ロ口 エ工 タ夕 ト卜 ニ二 ハ八 へヘ ー一 ソン シツ ばぱ びぴ ぶぷ べぺ ぼぽ バパ ビピ ブプ ベペ ボポ っつ ゃや ゅゆ ょよ ッツ ャヤ ュユ ョヨ');

/**
 * How a language's words are misread.
 *
 * @typedef {object} Misreadings
 * @property {string} alphabet letters that may be missing or replaced; empty when only `accents` and
 *   `lookalikes` are worth a guess
 * @property {Change[]} accents changes that may occur many times in a word
 * @property {Change[]} lookalikes changes that occur once or twice in a word
 */

/** @typedef {{from: string, to: string, cost: number}} Change */

/** @type {Record<string, Misreadings>} */
export const MISREADINGS = {
    ru: {
        alphabet: 'абвгдеёжзийклмнопрстуфхцчшщъыьэюя',
        accents: readChanges(COST.homoglyph, HOMOGLYPHS).filter(({to}) => /\p{Script=Cyrillic}/u.test(to)),
        lookalikes: CYRILLIC_LOOKALIKES,
    },
    sk: {
        alphabet: 'aáäbcčdďeéfghiíjklĺľmnňoóôpqrŕsštťuúvwxyýzž',
        accents: [...LATIN_ACCENTS, ...readChanges(COST.homoglyph, HOMOGLYPHS).filter(({to}) => /\p{Script=Latin}/u.test(to))],
        lookalikes: LATIN_LOOKALIKES,
    },
    ja: {alphabet: '', accents: [], lookalikes: JAPANESE_LOOKALIKES},
};

/**
 * Lists what a word may have been, with the cost of each guess.
 *
 * @param {string} text the looked-up text; only its first word is used, or its first two when a
 *   space may have split a word
 * @param {Misreadings} misreadings
 * @returns {Map<string, number>} cheapest guesses first
 */
export function guessWords(text, {alphabet, accents, lookalikes}) {
    const guesses = new Map();
    const add = (word, cost) => {
        if (word.length > 0 && cost < (guesses.get(word) ?? Infinity)) { guesses.set(word, cost); }
    };

    for (const [word, cost] of splitWord(text)) {
        const accented = applyChanges(word, accents, 4);
        for (const [guess, accentCost] of accented) { add(guess, cost + accentCost); }

        for (const [guess, lookalikeCost] of applyChanges(word, [...lookalikes, ...accents], 2)) { add(guess, cost + lookalikeCost); }
        if (alphabet.length > 0 && word.length >= MIN_LENGTH_FOR_ANY_LETTER) {
            for (const [guess, letterCost] of changeOneLetter(word, alphabet)) { add(guess, cost + letterCost); }
        }
    }
    guesses.delete(text);
    return new Map([...guesses].sort(([, a], [, b]) => a - b).slice(0, MAX_GUESSES));
}

/** The first word of the text, and the word it may be a part of when a line break or a space split it. */
function splitWord(text) {
    const [first = '', second = ''] = text.toLowerCase().split(' ').map((word) => word.replace(/[^\p{Letter}\p{Number}|!-]+$/u, ''));
    const words = new Map([[first.replace(/[-!]+$/, ''), 0]]);
    if (second.length > 0) {
        const isHyphenated = first.endsWith('-');
        words.set(first.replace(/-$/, '') + second, isHyphenated ? COST.hyphenation : COST.lookalike);
    }
    return words;
}

/**
 * Applies up to `count` of the changes to a word, each to its own part of the word.
 *
 * @param {string} word
 * @param {Change[]} changes
 * @param {number} count
 * @returns {Map<string, number>} the changed words and their costs
 */
function applyChanges(word, changes, count) {
    const results = new Map([[word, 0]]);
    // `start`: the part before it has its changes already
    let states = [{word, start: 0, cost: 0}];
    for (let i = 0; i < count; ++i) {
        const nextStates = [];
        for (const state of states) {
            for (const {from, to, cost} of changes) {
                let index = state.word.indexOf(from, state.start);
                while (index >= 0) {
                    if (results.size >= MAX_GUESSES) { return results; }
                    const changed = state.word.slice(0, index) + to + state.word.slice(index + from.length);
                    const totalCost = state.cost + cost;
                    if (totalCost < (results.get(changed) ?? Infinity)) { results.set(changed, totalCost); }
                    nextStates.push({word: changed, start: index + to.length, cost: totalCost});
                    index = state.word.indexOf(from, index + 1);
                }
            }
        }
        states = nextStates;
    }
    return results;
}

/** Removes, adds, replaces or swaps one letter anywhere in the word. */
function* changeOneLetter(word, alphabet) {
    for (let i = 0; i <= word.length; ++i) {
        const before = word.slice(0, i);
        const after = word.slice(i);
        for (const letter of alphabet) { yield [before + letter + after, COST.letter]; }
        if (after.length === 0) { continue; }

        const isEdge = i === 0 || i === word.length - 1;
        yield [before + after.slice(1), isEdge ? COST.edge : COST.letter];
        for (const letter of alphabet) { yield [before + letter + after.slice(1), COST.substitution]; }
        if (after.length > 1) { yield [before + after[1] + after[0] + after.slice(2), COST.letter]; }
    }
}

/**
 * Reads changes in both directions from a list such as "aá m-rn".
 *
 * @param {number} cost
 * @param {string} list
 * @returns {Change[]}
 */
function readChanges(cost, list) {
    return list.split(' ').flatMap((pair) => {
        const [first, second] = pair.includes('-') ? pair.split('-') : [...pair];
        return [{from: first, to: second, cost}, {from: second, to: first, cost}];
    });
}
