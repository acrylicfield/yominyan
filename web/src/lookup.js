import {LanguageTransformer} from 'yomitan/js/language/language-transformer.js';
import {Translator} from 'yomitan/js/language/translator.js';
import {createAccentReplacements, getStarts, selectAccentedWords} from './accents.js';
import {createTermEntry, DictionaryDatabase, FixedTerms} from './dictionary-database.js';
import {fold} from './highlight.js';
import {detectLanguages, getEastAsianRest, isLatin, isSingleCharacter, LANGUAGES, REVERSE_DIRECTIONS} from './languages.js';
import {guessWords} from './misreadings.js';
import {getTranslations} from './translations.js';

/** Longer selections are cut; Yomitan scans from the start of the text anyway. */
const MAX_TEXT_LENGTH = 100;

/**
 * Where a text without spaces is cut. Yomitan looks up every shorter start of such a text, so long
 * texts take long; its own default is 16.
 */
const MAX_LETTER_SCAN_LENGTH = 24;

/** The languages in whose definitions a text is searched. */
const TRANSLATION_LANGUAGES = LANGUAGES.filter(({direction}) => REVERSE_DIRECTIONS.has(direction));

/** Most definition matches one lookup shows. */
const MAX_DEFINITION_MATCHES = 50;

/** Most similar words shown when nothing matches exactly. */
const MAX_SIMILAR_WORDS = 4;

/** How much more than the best similar word's cost another one may have. */
const SIMILAR_COST_RANGE = 0.3;

/** The highest cost of words that differ only in accents. */
const MAX_ACCENT_COST = 0.45;

/** Most base forms searched in definitions besides the text itself. */
const MAX_BASE_FORMS = 12;

/**
 * An entry to show and the language of its headword. Entries for the text itself also have the
 * priority of their dictionary, the highest being 0; entries that belong together share one.
 *
 * @typedef {{entry: import('dictionary').DictionaryEntry, language: string, priority?: number}} Result
 */

/**
 * @typedef {object} LookupResults
 * @property {Result[]} headwords entries whose headword matches the text
 * @property {Result[]} characters entries that describe single Chinese characters of the text
 * @property {Result[]} definitionMatches entries whose definitions contain the text
 * @property {string[]} similarWords the words the results are for, when they are not for the text itself
 * @property {string[]} searchedForms the text and its base forms, as searched in definitions
 * @property {boolean} hasDictionaries false when no enabled dictionary covers the direction
 */

/** Finds entries with Yomitan's `Translator`, in the direction the text calls for. */
export class Lookup {
    /** @param {import('./bridge.js').Bridge} bridge */
    constructor(bridge) {
        this._bridge = bridge;
        this._database = new DictionaryDatabase(bridge);
        this._translator = new Translator(this._database);
        this._translator.prepare();
        // one for all lookups, because a new one asks the database for every tag again
        this._rankedTerms = new FixedTerms(bridge, []);
        this._rankingTranslator = new Translator(this._rankedTerms);

        this._transformers = new Map();
        for (const {code, transforms} of LANGUAGES) {
            if (typeof transforms === 'undefined') { continue; }
            const transformer = new LanguageTransformer();
            transformer.addDescriptor(transforms);
            this._transformers.set(code, transformer);
        }
        this.refresh();
    }

    /** Reads the enabled dictionaries and the settings again. Call it after they changed. */
    refresh() {
        this._translator.clearDatabaseCaches();
        this._rankingTranslator.clearDatabaseCaches();
        this._dictionaries = this._bridge.getEnabledDictionaries().map((dictionary, index) => ({...dictionary, index}));
        this._findsSimilarWords = this._bridge.getSettings().findsSimilarWords;
    }

    /**
     * @param {string} text
     * @param {string} direction `auto`, or a direction from `LANGUAGES`
     * @returns {Promise<LookupResults>}
     */
    async find(text, direction = 'auto') {
        const query = normalizeText(text);
        const results = await this._findAll(query, direction);

        const rest = results.headwords.length === 0 ? getEastAsianRest(query) : '';
        return rest.length > 0 ? await this._findAll(rest, direction) : results;
    }

    /** @returns {Promise<LookupResults>} */
    async _findAll(query, direction) {
        const languages = direction === 'auto' ? detectLanguages(query) : LANGUAGES.filter((language) => language.direction === direction);
        const definitionDictionaries = this._getDefinitionDictionaries(query, languages);

        const codes = new Set(languages.map(({code}) => code));
        const hasDictionaries = definitionDictionaries.length > 0 || this._dictionaries.some(({sourceLanguage}) => codes.has(sourceLanguage));

        const accentedWords = this._findAccentedWords(query, languages);
        const isChosen = direction !== 'auto';
        const romanized = await this._findRomanized(query, isChosen ? languages : LANGUAGES, isChosen);
        const romanizedKeys = new Set(romanized.map(({entry}) => getHeadwordKey(entry)));
        const written = await this._findWithAccents(query, languages, accentedWords);
        const headwords = [...romanized, ...written.filter(({entry}) => !romanizedKeys.has(getHeadwordKey(entry)))];
        // before the search in definitions, which follows the order of the headwords
        if (new Set(headwords.map(({language}) => language)).size > 1) { sortHeadwords(headwords); }
        const inDefinitions = await this._findInDefinitions(query, TRANSLATION_LANGUAGES, definitionDictionaries, headwords, accentedWords.get(query));
        const results = {headwords, ...inDefinitions};

        // a text that only lacks accents, or that spells out a word, such as "nǐ hǎo", was not misread
        const guessesWords = this._findsSimilarWords && accentedWords.size === 0 && romanized.length === 0 && !this._isReading(query);
        const similarWords = guessesWords ? await this._addSimilarWords(query, languages, definitionDictionaries, results) : [];

        const showsCharacters = headwords.length === 0 || isSingleCharacter(query);
        const characters = showsCharacters ? await this._findCharacters(query, languages) : [];
        // a romanized word is found in dictionaries of languages that the script of the text does not name
        return {...results, characters, similarWords, hasDictionaries: hasDictionaries || headwords.length > 0};
    }

    /** The dictionaries whose definitions may contain the text, because it is in the language of their definitions. */
    _getDefinitionDictionaries(query, languages) {
        const translated = this._dictionaries.filter(({targetLanguage}) => TRANSLATION_LANGUAGES.some(({code}) => code === targetLanguage));
        if (languages.some(({direction}) => REVERSE_DIRECTIONS.has(direction))) { return translated; }

        // an English word finds Chinese ones also after the user picked Chinese
        const codes = new Set(languages.map(({code}) => code));
        return isLatin(query) ? translated.filter(({sourceLanguage}) => codes.has(sourceLanguage)) : [];
    }

    /**
     * Adds the results of the words that the text may have been before it was misread.
     *
     * @param {Pick<LookupResults, 'headwords'|'definitionMatches'|'searchedForms'>} results what the text itself finds; changed in place
     * @returns {Promise<string[]>} the words whose results were added
     */
    async _addSimilarWords(query, languages, definitionDictionaries, results) {
        const hasExactDefinitions = results.definitionMatches.length > 0;
        const inDefinitions = hasExactDefinitions ? null : this._findSimilarWordInDefinitions(query, languages, definitionDictionaries);
        // an exact match in definitions leaves only lost accents as a reason to look further
        const maxCost = hasExactDefinitions ? MAX_ACCENT_COST : (inDefinitions?.cost ?? Infinity) + SIMILAR_COST_RANGE;

        const similarHeadwords = await this._findSimilarHeadwords(query, languages, results.headwords, maxCost);
        const similarWords = new Set();
        for (const {word, entries} of similarHeadwords) {
            results.headwords.push(...entries);
            similarWords.add(word);
        }

        const bestCost = similarHeadwords[0]?.cost ?? Infinity;
        const usesDefinitions = inDefinitions !== null && inDefinitions.cost <= bestCost + SIMILAR_COST_RANGE;
        if (similarWords.size > 0 || usesDefinitions) { sortHeadwords(results.headwords); }

        if (usesDefinitions) {
            Object.assign(results, await this._findInDefinitions(inDefinitions.word, languages, definitionDictionaries, results.headwords));
            const isShown = [...similarWords].some((word) => fold(word) === inDefinitions.word);
            if (!isShown) { similarWords.add(inDefinitions.word); }
        } else if (hasExactDefinitions && similarWords.size > 0) {
            // the added headwords have translations that the first search did not know
            results.definitionMatches = await this._searchDefinitions(
                results.searchedForms, TRANSLATION_LANGUAGES, definitionDictionaries, results.headwords,
            );
        }
        return [...similarWords];
    }

    /**
     * Finds headwords that the first word of the text may have been before it was misread.
     *
     * @param {Result[]} exactResults what the text itself finds
     * @param {number} maxCost leaves out guesses that cost more, see `guessWords`
     * @returns {Promise<{word: string, cost: number, entries: Result[]}[]>} each language's best guess first
     */
    async _findSimilarHeadwords(query, languages, exactResults, maxCost) {
        const results = [];
        const shown = new Set();
        for (const language of languages) {
            const dictionaries = this._getDictionariesFrom(language).map(({title}) => title);
            if (!language.misreadings || dictionaries.length === 0 || isMatched(query, language, exactResults)) { continue; }

            const guesses = guessWords(query, language.misreadings);
            const terms = [...guesses.keys()].filter((word) => guesses.get(word) <= maxCost);
            if (terms.length === 0) { continue; }

            const known = this._bridge.query('findKnownHeadwords', {terms, dictionaries, inReadings: language.hasKanaReadings ?? false});
            for (const word of selectBest(known, guesses)) {
                const entries = await this._findHeadwords(word, [language]);
                const newEntries = entries.filter(({entry}) => entry.maxOriginalTextLength === word.length && !shown.has(getHeadwordKey(entry)));
                if (newEntries.length === 0) { continue; }

                for (const {entry} of newEntries) { shown.add(getHeadwordKey(entry)); }
                results.push({word, cost: guesses.get(word), entries: newEntries});
            }
        }
        return results;
    }

    /**
     * Finds the word in definitions that the first word of the text may have been.
     *
     * @returns {?{word: string, cost: number}} the word as the full-text index has it, without accents
     */
    _findSimilarWordInDefinitions(query, languages, dictionaries) {
        const misreadings = languages.find((language) => language.misreadings)?.misreadings;
        if (dictionaries.length === 0 || !misreadings) { return null; }

        // the search in definitions ignores accents
        const guesses = new Map();
        for (const [word, cost] of guessWords(query, misreadings)) {
            const folded = fold(word);
            if (!guesses.has(folded)) { guesses.set(folded, cost); }
        }
        const known = this._bridge.query('findKnownWords', {terms: [...guesses.keys()], dictionaries: dictionaries.map(({title}) => title)});
        const [word] = selectBest(known, guesses);
        return typeof word === 'undefined' ? null : {word, cost: guesses.get(word)};
    }

    /**
     * Finds the words that the text, or a shorter start of it, stands for when accents are missing.
     *
     * @returns {Map<string, string[]>} the words of each start that has some
     */
    _findAccentedWords(query, languages) {
        const dictionaries = languages.filter(({hasOptionalAccents}) => hasOptionalAccents).flatMap((language) => this._getDictionariesFrom(language));
        if (dictionaries.length === 0) { return new Map(); }

        const starts = getStarts(query);
        const found = this._bridge.query('findAccentedHeadwords', {terms: starts.map(fold), dictionaries: dictionaries.map(({title}) => title)});

        const accentedWords = new Map();
        for (const [i, start] of starts.entries()) {
            const words = found.filter(({index}) => index === i).map(({term}) => term);
            const selected = selectAccentedWords(start, words);
            if (selected.length > 0) { accentedWords.set(start, selected); }
        }
        return accentedWords;
    }

    /**
     * Looks the text up in each language's own dictionaries, and with it the words it stands for when
     * accents are missing.
     *
     * @param {Map<string, string[]>} accentedWords what `_findAccentedWords` returns
     */
    async _findWithAccents(query, languages, accentedWords) {
        const textReplacements = createAccentReplacements(accentedWords);
        const results = [];
        for (const language of languages) {
            const exact = await this._findHeadwords(query, [language]);
            const hasAccentedWords = language.hasOptionalAccents && accentedWords.size > 0;
            const accented = hasAccentedWords ? await this._findHeadwords(query, [language], {textReplacements}) : [];
            results.push(...addAccented(exact, accented));
        }
        return results;
    }

    /**
     * Looks the text up in each language's own dictionaries.
     *
     * @param {Partial<import('translation').FindTermsOptions>} [changedOptions] such as `deinflect: false`, to
     *   find the text only as it is written
     */
    async _findHeadwords(query, languages, changedOptions = {}) {
        const results = [];
        for (const language of languages) {
            const dictionaries = this._getDictionariesFrom(language);
            if (dictionaries.length === 0 || query.length === 0) { continue; }

            const text = language.scanning === 'letter' ? query.slice(0, MAX_LETTER_SCAN_LENGTH) : query;
            const options = {...createFindTermsOptions(language, dictionaries), ...changedOptions};
            const {dictionaryEntries} = await this._translator.findTerms('group', text, options);
            results.push(...dictionaryEntries.map((entry) => ({entry, language: language.code, priority: entry.dictionaryIndex})));
        }
        return results;
    }

    /**
     * Finds words that the whole text spells in Latin letters, such as "neko" and "nǐ hǎo". Shorter
     * matches are left out, because the start of nearly every English word is a Japanese syllable.
     *
     * @param {boolean} isChosen whether the user picked the languages
     */
    async _findRomanized(query, languages, isChosen) {
        if (!isLatin(query)) { return []; }

        const word = query.replace(/[^\p{Letter}\p{Number}]+$/u, '');
        const results = [];
        for (const language of languages.filter(({isRomanized}) => isRomanized)) {
            const {getSpellings} = language;
            const spellings = getSpellings?.(word) ?? [word];
            for (const spelling of new Set([...spellings, ...this._findGuessedReadings(word, language, isChosen)])) {
                // spellings are complete already, so changing or shortening them finds nothing more
                const headwords = await this._findHeadwords(spelling, [language], {deinflect: typeof getSpellings === 'undefined'});
                results.push(...headwords.filter(({entry}) => entry.maxOriginalTextLength === spelling.length));
            }
        }
        return results;
    }

    /** Returns the readings that the text may stand for and that the language's dictionaries have. */
    _findGuessedReadings(query, language, isChosen) {
        const dictionaries = this._getDictionariesFrom(language).map(({title}) => title);
        const terms = dictionaries.length > 0 ? language.guessReadings?.(query, isChosen) ?? [] : [];
        if (terms.length === 0) { return []; }

        const known = new Set(this._bridge.query('findKnownHeadwords', {terms, dictionaries, inReadings: true}).map(({term}) => term));
        return terms.filter((term) => known.has(term));
    }

    /** Whether the text is the reading of a word in a language that has dictionaries, also when they lack the word. */
    _isReading(query) {
        return LANGUAGES.some((language) => (
            language.guessReadings?.(query, false).length > 0 && this._getDictionariesFrom(language).length > 0
        ));
    }

    /** Finds the entries of kanji and hanzi dictionaries for each character of the text. */
    async _findCharacters(query, languages) {
        const results = [];
        for (const language of languages) {
            const dictionaries = this._getDictionariesFrom(language);
            if (!language.hasCharacterEntries || dictionaries.length === 0) { continue; }

            const entries = await this._translator.findKanji(query.slice(0, MAX_LETTER_SCAN_LENGTH), {
                enabledDictionaryMap: createEnabledDictionaryMap(dictionaries),
                removeNonJapaneseCharacters: false,
            });
            results.push(...entries.map((entry) => ({entry, language: language.code})));
        }
        return results;
    }

    _getDictionariesFrom({code}) {
        return this._dictionaries.filter(({sourceLanguage}) => sourceLanguage === code);
    }

    /**
     * The text and the base forms it may come from: English ones from Yomitan's transforms, and
     * the lemmas that form-of entries in the languages' dictionaries name.
     *
     * @param {string[]} accentedWords words that the text stands for when accents are missing
     */
    async _getSearchedForms(query, languages, accentedWords) {
        const text = query.toLowerCase();
        if (text.length === 0) { return []; }
        // the search ignores accents, so "súd" would find the same as "sud"
        const forms = new Map([[fold(text), text]]);
        const addForm = (form) => {
            const folded = fold(form);
            if (!forms.has(folded)) { forms.set(folded, form); }
        };

        const codes = new Set(languages.map(({code}) => code));
        const dictionaries = createEnabledDictionaryMap(this._dictionaries.filter(({sourceLanguage}) => codes.has(sourceLanguage)));
        for (const {definitions} of await this._database.findTermsBulk([...new Set([query, text, ...accentedWords])], dictionaries)) {
            for (const definition of definitions) {
                if (Array.isArray(definition)) { addForm(definition[0].toLowerCase()); }
            }
        }

        for (const transformer of this._transformers.values()) {
            for (const {text: form} of transformer.transform(text)) {
                if (form.length > 1) { addForm(form); }
            }
        }
        return [...forms.values()].slice(0, MAX_BASE_FORMS + 1);
    }

    /**
     * Searches inside definitions for the text and its base forms.
     *
     * @param {Result[]} headwords see `_searchDefinitions`
     * @param {string[]} [accentedWords] see `_getSearchedForms`
     * @returns {Promise<Pick<LookupResults, 'searchedForms'|'definitionMatches'>>}
     */
    async _findInDefinitions(text, languages, dictionaries, headwords, accentedWords = []) {
        const searchedForms = dictionaries.length > 0 ? await this._getSearchedForms(text, languages, accentedWords) : [];
        if (searchedForms.length === 0) { return {searchedForms, definitionMatches: []}; }
        return {searchedForms, definitionMatches: await this._searchDefinitions(searchedForms, languages, dictionaries, headwords)};
    }

    /**
     * Searches inside definitions, leaving out the entries that `headwords` shows. Entries for the
     * translations in `headwords` come first.
     *
     * @param {string[]} searchedForms
     * @param {Result[]} headwords in the order in which the page shows them
     * @returns {Promise<Result[]>} best match first
     */
    async _searchDefinitions(searchedForms, languages, dictionaries, headwords) {
        const rows = this._bridge.query('reverseSearch', {
            forms: searchedForms,
            translations: getTranslations(headwords),
            articles: languages.flatMap(({articles = []}) => articles),
            dictionaries: dictionaries.map(({title}) => title),
            limit: MAX_DEFINITION_MATCHES,
        });

        const shown = new Set(headwords.flatMap(({entry}) => entry.definitions.map(({id}) => id)));
        const newRows = rows.filter(({id}) => !shown.has(id));
        return this._createRankedResults(newRows, searchedForms[0]);
    }

    /**
     * Groups rows into entries as `Translator` does for a lookup, then puts them back in the
     * order of the rows.
     */
    async _createRankedResults(rows, text) {
        const results = [];
        const ranks = new Map(rows.map(({id}, rank) => [id, rank]));

        for (const language of LANGUAGES) {
            const dictionaries = this._getDictionariesFrom(language);
            const titles = new Set(dictionaries.map(({title}) => title));
            const entries = rows.filter(({dictionary}) => titles.has(dictionary)).map(createTermEntry);
            if (entries.length === 0) { continue; }

            this._rankedTerms.entries = entries;
            const options = {...createFindTermsOptions(language, dictionaries), deinflect: false};
            const {dictionaryEntries} = await this._rankingTranslator.findTerms('group', text, options);
            results.push(...dictionaryEntries.map((entry) => ({entry, language: language.code})));
        }

        const rank = ({entry}) => Math.min(...entry.definitions.map(({id}) => ranks.get(id)));
        return results.sort((a, b) => rank(a) - rank(b));
    }
}

/** Whether the results leave no doubt about the word: they cover its first word, or a whole text without spaces. */
function isMatched(query, {scanning}, results) {
    if (scanning === 'word') { return results.length > 0; }
    const isSentence = query.length > MAX_LETTER_SCAN_LENGTH / 2;
    return isSentence || results.some(({entry}) => entry.maxOriginalTextLength === query.length);
}

/**
 * Picks the existing words that are nearly as good a guess as the best one.
 *
 * @param {{term: string, count: number}[]} known the guesses that exist, and how common they are
 * @param {Map<string, number>} guesses each guess's cost
 * @returns {string[]} best guess first
 */
function selectBest(known, guesses) {
    const cost = ({term}) => guesses.get(term);
    const sorted = known.sort((a, b) => cost(a) - cost(b) || b.count - a.count);

    const nearlyBest = sorted.filter((word) => cost(word) <= cost(sorted[0]) + SIMILAR_COST_RANGE);
    return nearlyBest.slice(0, MAX_SIMILAR_WORDS).map(({term}) => term);
}

/** Identifies an entry's headword, which several forms can lead to. */
function getHeadwordKey({headwords: [{term, reading}]}) {
    return `${term}\n${reading}`;
}

/**
 * Adds the entries of accented words to those that the text itself finds in the same language. Where
 * both match the same part of the text, the accented words follow the text's own entries, and all of
 * them get the highest priority among them, so that no other language comes between.
 *
 * @param {Result[]} exact
 * @param {Result[]} accented may repeat entries of `exact`
 * @returns {Result[]} longer matches first
 */
function addAccented(exact, accented) {
    const shown = new Set(exact.map(({entry}) => getHeadwordKey(entry)));
    const added = accented.filter(({entry}) => !shown.has(getHeadwordKey(entry)));

    for (const length of new Set(added.map(getMatchLength))) {
        const hasLength = (result) => getMatchLength(result) === length;
        const exactMatches = exact.filter(hasLength);
        if (exactMatches.length === 0) { continue; }

        const group = [...exactMatches, ...added.filter(hasLength)];
        const highest = Math.min(...group.map(({priority}) => priority));
        for (const result of group) { result.priority = highest; }
    }
    return [...exact, ...added].sort((a, b) => getMatchLength(b) - getMatchLength(a));
}

/** How much of the text the entry matches. */
function getMatchLength({entry}) {
    return entry.maxOriginalTextLength;
}

/**
 * Puts entries of several lookups into one order: longer matches first, then by the priority of
 * their dictionaries. Entries where both are equal stay in the order Yomitan gave them.
 *
 * @param {Result[]} headwords
 */
function sortHeadwords(headwords) {
    headwords.sort((a, b) => getMatchLength(b) - getMatchLength(a) || a.priority - b.priority);
}

/**
 * Puts the text on one line and drops quotes, brackets and dashes before its first word.
 *
 * @param {string} text
 */
function normalizeText(text) {
    // text from PDFs and macOS often has "й" as two characters, and the app stores it as one
    const composed = text.normalize('NFC');
    // soft hyphens are invisible and would split the word
    const joined = composed.replaceAll('\u00AD', '');

    const fromFirstWord = joined.replace(/^[^\p{Letter}\p{Number}]+/u, '');
    return fromFirstWord.replace(/\s+/gu, ' ').trim().slice(0, MAX_TEXT_LENGTH);
}

/** Yomitan's default options, with the scanning it recommends for the language. */
function createFindTermsOptions({yomitanId, scanning}, dictionaries) {
    return {
        matchType: 'exact',
        deinflect: true,
        primaryReading: '',
        mainDictionary: '',
        sortFrequencyDictionary: null,
        sortFrequencyDictionaryOrder: 'descending',
        removeNonJapaneseCharacters: false,
        searchResolution: scanning,
        textReplacements: [null],
        enabledDictionaryMap: createEnabledDictionaryMap(dictionaries),
        excludeDictionaryDefinitions: null,
        language: yomitanId,
        useAllFrequencyDictionaries: false,
    };
}

function createEnabledDictionaryMap(dictionaries) {
    return new Map(dictionaries.map(({title, index}) => [title, {
        index,
        alias: title,
        allowSecondarySearches: false,
        partsOfSpeechFilter: true,
        useDeinflections: true,
    }]));
}
