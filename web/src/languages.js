import {englishTransforms} from 'yomitan/js/language/en/english-transforms.js';

const LATIN = /\p{Script=Latin}/u;
const HAN = /\p{Script=Han}/u;
const KANA = /[\p{Script=Hiragana}\p{Script=Katakana}]/u;

/**
 * A language Yominyan looks words up in.
 *
 * @typedef {object} Language
 * @property {string} code the code dictionaries use in `sourceLanguage` and `targetLanguage`
 * @property {string} yomitanId the language whose text rules Yomitan applies
 * @property {string} direction the lookups it takes part in, as in Direction.kt
 * @property {RegExp} script matches a letter of the language
 * @property {RegExp} [foreignScript] a text with such a letter is in another language
 * @property {'word'|'letter'} scanning where Yomitan may cut the text to find shorter matches
 * @property {boolean} [isRomanized] whether text in Latin letters may also be a word of the language
 * @property {boolean} [hasCharacterEntries] whether dictionaries describe its single characters
 * @property {object} [transforms] finds base forms to search in definitions
 * @property {string[]} [articles] words before a definition's actual word ("to read"), ignored when
 *   matching a whole definition
 */

/**
 * To add a language, add a row, and a direction in Direction.kt if it needs a new one.
 *
 * @type {Language[]}
 */
export const LANGUAGES = [
    {code: 'ru', yomitanId: 'ru', direction: 'fromRussian', script: /\p{Script=Cyrillic}/u, scanning: 'word'},
    // Yomitan has no Slovak; Czech has the rules Slovak needs
    {code: 'sk', yomitanId: 'cs', direction: 'toRussian', script: LATIN, scanning: 'word'},
    {
        code: 'en',
        yomitanId: 'en',
        direction: 'toRussian',
        script: LATIN,
        scanning: 'word',
        transforms: englishTransforms,
        articles: ['to', 'a', 'an', 'the'],
    },
    {
        code: 'ja',
        yomitanId: 'ja',
        direction: 'fromJapanese',
        script: new RegExp(`${HAN.source}|${KANA.source}`, 'u'),
        scanning: 'letter',
        isRomanized: true,
        hasCharacterEntries: true,
    },
    {code: 'zh', yomitanId: 'zh', direction: 'fromChinese', script: HAN, foreignScript: KANA, scanning: 'letter', hasCharacterEntries: true},
    {code: 'yue', yomitanId: 'yue', direction: 'fromChinese', script: HAN, foreignScript: KANA, scanning: 'letter', hasCharacterEntries: true},
    {code: 'ko', yomitanId: 'ko', direction: 'fromKorean', script: /\p{Script=Hangul}/u, scanning: 'letter'},
];

/** Directions whose lookups also search inside definitions. */
export const REVERSE_DIRECTIONS = new Set(['toRussian']);

/**
 * Picks the languages the text may be in, from the script of its first letter. Chinese characters
 * can be Japanese, Chinese or Cantonese.
 *
 * @param {string} text
 * @returns {Language[]}
 */
export function detectLanguages(text) {
    const [letter] = text.match(/\p{Letter}/u) ?? [''];
    const languages = LANGUAGES.filter(({script, foreignScript}) => script.test(letter) && !foreignScript?.test(text));
    return languages.length > 0 ? languages : LANGUAGES.filter(({script}) => script === LATIN);
}

/** @param {string} text */
export function isSingleCharacter(text) {
    return [...text].length === 1 && HAN.test(text);
}
