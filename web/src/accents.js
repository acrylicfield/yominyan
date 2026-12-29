import {escapeRegExp} from 'yomitan/js/core/utilities.js';
import {fold} from './highlight.js';

/**
 * Lists the text and its shorter starts, as Yomitan's `Translator` scans them word by word.
 *
 * @param {string} text
 * @returns {string[]} longest first
 */
export function getStarts(text) {
    const starts = [];
    let start = text;
    while (start.length > 0) {
        starts.push(start);
        start = start.substring(0, start.search(/[^\p{Letter}][\p{Letter}\p{Number}]*$/u));
    }
    return starts;
}

/**
 * Picks the words that the text may stand for when some of its accents are missing.
 *
 * @param {string} text
 * @param {string[]} words every word with accents that equals the text without them
 * @returns {string[]} none when the text is one of the words, apart from capitals
 */
export function selectAccentedWords(text, words) {
    const lowercaseText = text.toLowerCase();
    if (words.some((word) => word.toLowerCase() === lowercaseText)) { return []; }
    return words.filter((word) => hasAccentsOf(text, word));
}

/**
 * Creates the `textReplacements` with which `Translator` looks up each word in place of the start
 * of the text that it belongs to.
 *
 * @param {Map<string, string[]>} accentedWords the words of each start
 */
export function createAccentReplacements(accentedWords) {
    return [...accentedWords].flatMap(([start, words]) => {
        const pattern = new RegExp(`^${escapeRegExp(start)}$`);
        return words.map((replacement) => [{pattern, replacement}]);
    });
}

/** Whether the word has every accent of the text, on the same letters. */
function hasAccentsOf(text, word) {
    const wordLetters = splitLetters(word);
    return splitLetters(text).every((letter, i) => letter === fold(letter) || letter === wordLetters[i]);
}

/** Splits a word into lowercase letters, each with its accents. */
function splitLetters(word) {
    return word.toLowerCase().normalize('NFD').match(/\P{Mark}\p{Mark}*/gu) ?? [];
}
