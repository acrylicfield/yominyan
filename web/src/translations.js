/** What a stress mark is in dictionaries: "большо́й". Headwords are mostly written without it. */
const STRESS_MARK = /\u0301/g;

/** Tags that continue the line they are in, as in GlossaryText.kt; every other tag starts a new one. */
const INLINE_TAGS = new Set(['span', 'a', 'ruby']);

/** Pronunciations, images, and folded sections, which hold examples, idioms and notes. */
const SKIPPED_TAGS = new Set(['rt', 'rp', 'img', 'details']);

/** `data.content` values of the parts around translations that are never folded. */
const SKIPPED_ROLES = new Set(['tags', 'backlink', 'Grammar-content', 'Etymology-content', 'extra-info', 'example-sentence']);

/** Commas, semicolons and slashes, except inside brackets. */
const SEPARATOR = /[,;/](?![^([]*[)\]])/;

/** A pair of brackets and the text in it. */
const BRACKETS = /\([^()]*\)|\[[^[\]]*\]/g;

/**
 * Usage labels in front of a translation: "зоол. собака", "исч. и неисч. время". They end in a period,
 * except "сленг", the only common one that wty-en-ru writes out.
 */
const LABELS = /^(?:(?:[^\s.]+\.|сленг(?=\s))\s*(?:(?:и|или)\s+)?)+(?=\S)/u;

/**
 * Lists the translations in entries, without examples, idioms, notes and stress marks. One with usage
 * labels in front is listed with and without them, because an abbreviation may belong to it.
 *
 * @param {import('./lookup.js').Result[]} results
 * @returns {string[]} each once, in the order in which the entries name them
 */
export function getTranslations(results) {
    const lines = results.flatMap(({entry, language}) => (
        entry.definitions.flatMap(({entries}) => entries.flatMap((definition) => getLines(definition, language)))
    ));
    const translations = lines
        .flatMap((line) => line.split(SEPARATOR))
        .flatMap(getSpellings)
        .flatMap((spelling) => [spelling, spelling.replace(LABELS, '')]);
    return [...new Set(translations)].filter((translation) => translation.length > 0);
}

/**
 * The text of a definition, one item per line.
 *
 * @param {import('dictionary-data').TermGlossary} definition
 * @param {string} sourceLanguage the language of the headword; text in it is left out
 */
function getLines(definition, sourceLanguage) {
    if (typeof definition === 'string') { return [definition]; }
    if (definition.type === 'text') { return [definition.text]; }
    if (definition.type !== 'structured-content') { return []; }

    const lines = [''];
    const addContent = (content) => {
        if (Array.isArray(content)) {
            content.forEach(addContent);
        } else if (typeof content === 'string') {
            lines[lines.length - 1] += content;
        } else if (content) {
            addElement(content);
        }
    };
    const addElement = ({tag, data, lang, content}) => {
        // "zh-Hant" is Chinese too
        const isInSourceLanguage = lang?.split('-')[0] === sourceLanguage;
        if (SKIPPED_TAGS.has(tag) || SKIPPED_ROLES.has(data?.content) || isInSourceLanguage) { return; }

        const isInline = INLINE_TAGS.has(tag);
        if (!isInline) { lines.push(''); }
        addContent(content);
        if (!isInline) { lines.push(''); }
    };
    addContent(definition.content);
    return lines;
}

/**
 * The words that a translation stands for. Brackets inside a word hold an optional part of it, so
 * "(по)нести́" is "нести" and "понести"; other brackets hold remarks.
 */
function getSpellings(translation) {
    const withoutBrackets = translation.replace(BRACKETS, ' ');
    const withOptionalParts = translation
        .replace(/(?<=[\p{Letter}\p{Mark}])\(([\p{Letter}\p{Mark}]+)\)|\(([\p{Letter}\p{Mark}]+)\)(?=\p{Letter})/gu, '$1$2')
        .replace(BRACKETS, ' ');
    return [withoutBrackets, withOptionalParts].map(normalize);
}

function normalize(text) {
    return text.normalize('NFC').replace(STRESS_MARK, '').replace(/\s+/g, ' ').trim();
}
