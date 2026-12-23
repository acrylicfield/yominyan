import {englishTransforms} from 'yomitan/js/language/en/english-transforms.js';

/**
 * The languages Yominyan looks words up in. To add one, add a row; its direction decides which
 * lookups it takes part in.
 *
 * - `code`: the code dictionaries use in `sourceLanguage` and `targetLanguage`
 * - `yomitanId`: the language whose text rules Yomitan applies. Yomitan has no Slovak; Czech has
 *   the rules Slovak needs.
 * - `script`: matches a letter of the language
 * - `articles`: words before a definition's actual word ("to read"), ignored when matching a whole
 *   definition
 */
export const LANGUAGES = [
    {code: 'ru', yomitanId: 'ru', script: /\p{Script=Cyrillic}/u, direction: 'fromRussian', transforms: null, articles: []},
    {code: 'sk', yomitanId: 'cs', script: /\p{Script=Latin}/u, direction: 'toRussian', transforms: null, articles: []},
    {code: 'en', yomitanId: 'en', script: /\p{Script=Latin}/u, direction: 'toRussian', transforms: englishTransforms, articles: ['to', 'a', 'an', 'the']},
];

/** Directions whose lookups also search inside definitions. */
export const REVERSE_DIRECTIONS = new Set(['toRussian']);

/**
 * Picks the lookup direction from the first letter of the text.
 *
 * @param {string} text
 * @returns {string} a `direction` of `LANGUAGES`
 */
export function detectDirection(text) {
    const [letter] = text.match(/\p{Letter}/u) ?? [''];
    const language = LANGUAGES.find(({script}) => script.test(letter));
    return (language ?? LANGUAGES.at(-1)).direction;
}
