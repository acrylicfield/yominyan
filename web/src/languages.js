import {englishTransforms} from 'yomitan/js/language/en/english-transforms.js';
import {MISREADINGS} from './misreadings.js';

const LATIN = /\p{Script=Latin}/u;
const HAN = /\p{Script=Han}/u;

/** A letter, or a number that is written as one, such as "〇". */
const LETTER = /[\p{Letter}\p{Letter_Number}]/gu;

/**
 * A language Yominyan looks words up in.
 *
 * @typedef {object} Language
 * @property {string} code the code dictionaries use in `sourceLanguage` and `targetLanguage`
 * @property {string} yomitanId the language whose text rules Yomitan applies
 * @property {string} voice the text-to-speech voice that reads its words, as a BCP 47 tag
 * @property {string} direction the lookups it takes part in, as in Direction.kt
 * @property {RegExp} script matches a letter of the language
 * @property {'word'|'letter'} scanning where Yomitan may cut the text to find shorter matches
 * @property {boolean} [isRomanized] whether text in Latin letters may also be the reading of a word, as
 *   "neko" and "nǐ hǎo"
 * @property {(text: string) => string[]} [getSpellings] the ways dictionaries may write a reading in Latin
 *   letters; without it, only the text as it is
 * @property {boolean} [hasCharacterEntries] whether dictionaries describe its single characters
 * @property {boolean} [hasKanaReadings] whether words can also be written the way they are read, as
 *   "切手" and "きって"
 * @property {object} [transforms] finds base forms to search in definitions
 * @property {import('./misreadings.js').Misreadings} [misreadings] how its words are misread; without
 *   it, only exact matches are found
 * @property {string[]} [articles] words before a definition's actual word ("to read"), ignored when
 *   matching a whole definition
 */

/**
 * To add a language, add a row, and a direction in Direction.kt if it needs a new one.
 *
 * @type {Language[]}
 */
export const LANGUAGES = [
    {code: 'ru', yomitanId: 'ru', voice: 'ru', direction: 'fromRussian', script: /\p{Script=Cyrillic}/u, scanning: 'word', misreadings: MISREADINGS.ru},
    // Yomitan has no Slovak; Czech has the rules Slovak needs
    {code: 'sk', yomitanId: 'cs', voice: 'sk', direction: 'toRussian', script: LATIN, scanning: 'word', misreadings: MISREADINGS.sk},
    {
        code: 'en',
        yomitanId: 'en',
        voice: 'en',
        direction: 'toRussian',
        script: LATIN,
        scanning: 'word',
        transforms: englishTransforms,
        articles: ['to', 'a', 'an', 'the'],
    },
    {
        code: 'ja',
        yomitanId: 'ja',
        voice: 'ja',
        direction: 'fromJapanese',
        script: /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}ー]/u,
        scanning: 'letter',
        isRomanized: true,
        hasCharacterEntries: true,
        hasKanaReadings: true,
        misreadings: MISREADINGS.ja,
    },
    {
        code: 'zh',
        yomitanId: 'zh',
        voice: 'zh-CN',
        direction: 'fromChinese',
        script: HAN,
        scanning: 'letter',
        isRomanized: true,
        getSpellings: getPinyinSpellings,
        hasCharacterEntries: true,
    },
    {code: 'yue', yomitanId: 'yue', voice: 'yue-HK', direction: 'fromChinese', script: HAN, scanning: 'letter', hasCharacterEntries: true},
    {code: 'ko', yomitanId: 'ko', voice: 'ko', direction: 'fromKorean', script: /\p{Script=Hangul}/u, scanning: 'letter'},
];

/** Directions whose lookups also search inside definitions. */
export const REVERSE_DIRECTIONS = new Set(['toRussian']);

/**
 * Picks the languages whose script has the most letters of the text's first word. A misread word can
 * mix scripts, and a Japanese one mixes kana with Chinese characters. Latin letters do not count next
 * to East Asian ones, because words such as "AA制" and "卡拉OK" contain both.
 *
 * @param {string} text
 * @returns {Language[]} several when their script is the same
 */
export function detectLanguages(text) {
    const letters = text.split(' ', 1)[0].match(LETTER) ?? [];
    const isEastAsian = LANGUAGES.some(({scanning, script}) => scanning === 'letter' && letters.some((letter) => script.test(letter)));
    const counts = LANGUAGES.map(({script}) => {
        if (isEastAsian && script === LATIN) { return 0; }
        return letters.filter((letter) => script.test(letter)).length;
    });
    const highest = Math.max(...counts);
    return LANGUAGES.filter(({script}, i) => (highest === 0 ? script === LATIN : counts[i] === highest));
}

/**
 * The ways a dictionary may write a text in pinyin. CC-CEDICT joins the syllables of a word, puts an
 * apostrophe before one that starts with a vowel, and capitalizes names: "nǐhǎo", "Xī'ān".
 *
 * @param {string} text
 * @returns {string[]} the text itself first
 */
function getPinyinSpellings(text) {
    const withApostrophes = text.replaceAll('’', '\'').replace(/ (?=[aāáǎàoōóǒòeēéěè])/gi, '\'');
    const joined = withApostrophes.replaceAll(' ', '');
    const lowerCase = joined.toLowerCase();
    const capitalized = lowerCase.charAt(0).toUpperCase() + lowerCase.slice(1);
    return [...new Set([text, joined, lowerCase, capitalized])];
}

/** @param {string} text */
export function isSingleCharacter(text) {
    return [...text].length === 1 && HAN.test(text);
}
