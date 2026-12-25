/**
 * Finds the ways a dictionary may write pinyin that the user typed. CC-CEDICT joins the syllables of a
 * word, puts an apostrophe before one that starts with a vowel, and capitalizes names: "nǐhǎo", "Xī'ān".
 */

import {normalizePinyin} from 'yomitan/js/language/zh/chinese.js';

/** The endings that each beginning of a syllable can have. */
const FINALS = {
    '': 'a ai an ang ao e ei en eng er o ou',
    'b': 'a ai an ang ao ei en eng i ian iao ie in ing o u',
    'p': 'a ai an ang ao ei en eng i ian iao ie in ing o ou u',
    'm': 'a ai an ang ao e ei en eng i ian iao ie in ing iu o ou u',
    'f': 'a an ang ei en eng o ou u',
    'd': 'a ai an ang ao e ei en eng i ia ian iao ie ing iu ong ou u uan ui un uo',
    't': 'a ai an ang ao e eng i ian iao ie ing ong ou u uan ui un uo',
    'n': 'a ai an ang ao e ei en eng i ian iang iao ie in ing iu ong ou u uan uo ü üe',
    'l': 'a ai an ang ao e ei eng i ia ian iang iao ie in ing iu o ong ou u uan un uo ü üe',
    'g': 'a ai an ang ao e ei en eng ong ou u ua uai uan uang ui un uo',
    'k': 'a ai an ang ao e ei en eng ong ou u ua uai uan uang ui un uo',
    'h': 'a ai an ang ao e ei en eng ong ou u ua uai uan uang ui un uo',
    'j': 'i ia ian iang iao ie in ing iong iu u uan ue un',
    'q': 'i ia ian iang iao ie in ing iong iu u uan ue un',
    'x': 'i ia ian iang iao ie in ing iong iu u uan ue un',
    'zh': 'a ai an ang ao e ei en eng i ong ou u ua uai uan uang ui un uo',
    'ch': 'a ai an ang ao e en eng i ong ou u ua uai uan uang ui un uo',
    'sh': 'a ai an ang ao e ei en eng i ou u ua uai uan uang ui un uo',
    'r': 'an ang ao e en eng i ong ou u ua uan ui un uo',
    'z': 'a ai an ang ao e ei en eng i ong ou u uan ui un uo',
    'c': 'a ai an ang ao e en eng i ong ou u uan ui un uo',
    's': 'a ai an ang ao e en eng i ong ou u uan ui un uo',
    'y': 'a an ang ao e i in ing o ong ou u uan ue un',
    'w': 'a ai an ang ei en eng o u',
};

const SYLLABLES = new Set(Object.entries(FINALS).flatMap(([initial, finals]) => finals.split(' ').map((final) => initial + final)));

/** The "r" that 儿 adds to the syllable before it, as in "yīdiǎnr". */
const ERHUA = 'r';

const MAX_SYLLABLE_LENGTH = 6;

/** Accents of the first to the fourth tone; the fifth, neutral one has none. */
const TONE_MARKS = ['\u0304', '\u0301', '\u030C', '\u0300', ''];

const ALL_TONES = [1, 2, 3, 4, 5];

/** Every syllable without a tone multiplies the guesses by five, so longer words are not guessed. */
const MAX_TONELESS_SYLLABLES = 4;

/** Most guesses for one text, so that ambiguous ones stay fast. */
const MAX_GUESSES = 3000;

/**
 * The ways a dictionary may write pinyin that has its tone marks.
 *
 * @param {string} text
 * @returns {string[]} the text itself first
 */
export function getPinyinSpellings(text) {
    const withApostrophes = text.replaceAll('’', '\'').replace(/ (?=[aāáǎàoōóǒòeēéěè])/gi, '\'');
    const joined = withApostrophes.replaceAll(' ', '');
    const lowerCase = joined.toLowerCase();
    return [...new Set([text, joined, lowerCase, capitalize(lowerCase)])];
}

/**
 * Guesses the readings of pinyin whose tones are numbers or missing, such as "ni3hao3" and "nihao".
 *
 * @param {string} text
 * @param {boolean} isChinese whether the user chose Chinese. Otherwise a single syllable needs a tone
 *   number, because "he", "can" and "long" are rather English words.
 * @returns {string[]} readings that may exist; empty when the text is not such pinyin
 */
export function guessPinyinReadings(text, isChinese) {
    const plain = text.toLowerCase().replaceAll('u:', 'ü').replaceAll('v', 'ü').replaceAll('’', '\'');
    if (!/^[a-zü0-5' -]+$/.test(plain)) { return []; }

    const guesses = new Set();
    for (const syllables of splitText(plain)) {
        const tonelessCount = syllables.filter(({tone}) => tone === null).length;
        const isAmbiguous = syllables.length === 1 && tonelessCount === 1 && !isChinese;
        if (isAmbiguous || tonelessCount > MAX_TONELESS_SYLLABLES) { continue; }

        for (const marked of markTones(syllables)) {
            const joined = marked.reduce((word, syllable) => word + (/^[aoeāáǎàōóǒòēéěè]/.test(syllable) ? '\'' : '') + syllable);
            for (const reading of [joined, capitalize(joined), marked.join(' ')]) { guesses.add(reading); }
            if (guesses.size >= MAX_GUESSES) { return [...guesses]; }
        }
    }
    return [...guesses];
}

/**
 * Whether two texts are the same pinyin, despite spaces, apostrophes and capitals.
 *
 * @param {string} first
 * @param {string} second
 * @param {boolean} ignoresTones
 */
export function isSamePinyin(first, second, ignoresTones) {
    const simplify = (text) => {
        const normalized = normalizePinyin(text);
        return ignoresTones ? normalized.normalize('NFD').replace(/[\u0300\u0301\u0304\u030C]/g, '') : normalized;
    };
    return simplify(first) === simplify(second);
}

/** @typedef {{text: string, tone: ?number}} Syllable */

/**
 * Splits a text into syllables in every possible way: "xian" is one syllable or "xi" and "an".
 *
 * @returns {Syllable[][]} the fewest syllables first
 */
function splitText(text) {
    let splits = [[]];
    for (const [i, part] of text.split(/[' -]+/).filter((part) => part.length > 0).entries()) {
        const partSplits = splitPart(part, i === 0);
        splits = splits.flatMap((before) => partSplits.map((syllables) => [...before, ...syllables]));
        if (splits.length > MAX_GUESSES) { return []; }
    }
    return splits.filter((syllables) => syllables.length > 0).sort((a, b) => a.length - b.length);
}

/** @returns {Syllable[][]} */
function splitPart(part, isStart) {
    if (part.length === 0) { return [[]]; }

    const splits = [];
    for (let length = Math.min(MAX_SYLLABLE_LENGTH, part.length); length > 0; --length) {
        // "nue" and "lue" are only written without the dots by keyboards
        const text = part.slice(0, length).replace(/^([nl])ue$/, '$1üe');
        if (!SYLLABLES.has(text) && (isStart || text !== ERHUA)) { continue; }

        const [digit = ''] = part.slice(length).match(/^\d/) ?? [];
        const tone = digit === '' ? null : Number(digit) || 5;
        for (const rest of splitPart(part.slice(length + digit.length), false)) { splits.push([{text, tone}, ...rest]); }
    }
    return splits;
}

/** Writes the syllables with their tones, and with every tone where it is missing. */
function markTones(syllables) {
    let words = [[]];
    for (const {text, tone} of syllables) {
        const tones = text === ERHUA ? [5] : tone === null ? ALL_TONES : [tone];
        words = words.flatMap((word) => tones.map((each) => [...word, markTone(text, each)]));
    }
    return words;
}

/** The accent goes on "a" or "e", on the "o" of "ou", and otherwise on the last vowel. */
function markTone(syllable, tone) {
    const vowel = syllable.match(/[ae]|o(?=u)/) ?? syllable.match(/[iouü](?=[^iouü]*$)/);
    if (vowel === null) { return syllable; }
    const end = vowel.index + 1;
    return (syllable.slice(0, end) + TONE_MARKS[tone - 1] + syllable.slice(end)).normalize('NFC');
}

function capitalize(word) {
    return word.charAt(0).toUpperCase() + word.slice(1);
}
