import {LanguageTransformer} from 'yomitan/js/language/language-transformer.js';
import {Translator} from 'yomitan/js/language/translator.js';
import {createTermEntry, DictionaryDatabase, FixedTerms} from './dictionary-database.js';
import {detectDirection, LANGUAGES, REVERSE_DIRECTIONS} from './languages.js';

/** Longer selections are cut; Yomitan scans from the start of the text anyway. */
const MAX_TEXT_LENGTH = 100;

/** Most definition matches one lookup shows. */
const MAX_DEFINITION_MATCHES = 50;

/** Most base forms searched in definitions besides the text itself. */
const MAX_BASE_FORMS = 12;

/**
 * An entry to show and the language of its headword.
 *
 * @typedef {{entry: import('dictionary').TermDictionaryEntry, language: string}} Result
 */

/**
 * @typedef {object} LookupResults
 * @property {Result[]} headwords entries whose headword matches the text
 * @property {Result[]} definitionMatches entries whose definitions contain the text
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

        this._transformers = new Map();
        for (const {code, transforms} of LANGUAGES) {
            if (transforms === null) { continue; }
            const transformer = new LanguageTransformer();
            transformer.addDescriptor(transforms);
            this._transformers.set(code, transformer);
        }
        this.refresh();
    }

    /** Reads the enabled dictionaries again. Call it after dictionaries changed. */
    refresh() {
        this._translator.clearDatabaseCaches();
        this._dictionaries = this._bridge.getEnabledDictionaries().map((dictionary, index) => ({...dictionary, index}));
    }

    /**
     * @param {string} text
     * @param {string} direction `auto`, or a direction from `LANGUAGES`
     * @returns {Promise<LookupResults>}
     */
    async find(text, direction = 'auto') {
        const query = normalizeText(text);
        const usedDirection = direction === 'auto' ? detectDirection(query) : direction;
        const languages = LANGUAGES.filter((language) => language.direction === usedDirection);
        const searchesDefinitions = REVERSE_DIRECTIONS.has(usedDirection);

        const codes = new Set(languages.map(({code}) => code));
        const definitionDictionaries = searchesDefinitions ? this._dictionaries.filter(({targetLanguage}) => codes.has(targetLanguage)) : [];
        const hasDictionaries = definitionDictionaries.length > 0 || this._dictionaries.some(({sourceLanguage}) => codes.has(sourceLanguage));

        const headwords = await this._findHeadwords(query, languages);
        const searchedForms = searchesDefinitions ? await this._getSearchedForms(query, languages) : [];
        const definitionMatches = await this._findInDefinitions(searchedForms, definitionDictionaries, languages, headwords);
        return {headwords, definitionMatches, searchedForms, hasDictionaries};
    }

    /** Looks the text up in each language's own dictionaries and merges the entries. */
    async _findHeadwords(query, languages) {
        const results = [];
        for (const {code, yomitanId} of languages) {
            const dictionaries = this._dictionaries.filter(({sourceLanguage}) => sourceLanguage === code);
            if (dictionaries.length === 0 || query.length === 0) { continue; }

            const {dictionaryEntries} = await this._translator.findTerms('group', query, createFindTermsOptions(yomitanId, dictionaries));
            results.push(...dictionaryEntries.map((entry) => ({entry, language: code})));
        }

        // each language's entries are in Yomitan's order; the stable sort keeps it where these are equal
        if (languages.length > 1) {
            results.sort(({entry: a}, {entry: b}) => b.maxOriginalTextLength - a.maxOriginalTextLength || a.dictionaryIndex - b.dictionaryIndex);
        }
        return results;
    }

    /**
     * The text and the base forms it may come from: English ones from Yomitan's transforms, and
     * the lemmas that form-of entries in the languages' dictionaries name.
     */
    async _getSearchedForms(query, languages) {
        const text = query.toLowerCase();
        if (text.length === 0) { return []; }
        const forms = new Set([text]);

        const codes = new Set(languages.map(({code}) => code));
        const dictionaries = createEnabledDictionaryMap(this._dictionaries.filter(({sourceLanguage}) => codes.has(sourceLanguage)));
        for (const {definitions} of await this._database.findTermsBulk([...new Set([query, text])], dictionaries)) {
            for (const definition of definitions) {
                if (Array.isArray(definition)) { forms.add(definition[0].toLowerCase()); }
            }
        }

        for (const transformer of this._transformers.values()) {
            for (const {text: form} of transformer.transform(text)) {
                if (form.length > 1) { forms.add(form); }
            }
        }
        return [...forms].slice(0, MAX_BASE_FORMS + 1);
    }

    /** Searches inside definitions; the app returns matching entries, best match first. */
    async _findInDefinitions(forms, dictionaries, languages, headwords) {
        if (forms.length === 0 || dictionaries.length === 0) { return []; }

        const rows = this._bridge.query('reverseSearch', {
            forms,
            articles: languages.flatMap(({articles}) => articles),
            dictionaries: dictionaries.map(({title}) => title),
            limit: MAX_DEFINITION_MATCHES,
        });

        const shown = new Set(headwords.flatMap(({entry}) => entry.definitions.map(({id}) => id)));
        const newRows = rows.filter(({id}) => !shown.has(id));
        return this._createRankedResults(newRows, forms[0]);
    }

    /**
     * Groups rows into entries as `Translator` does for a lookup, then puts them back in the
     * order of the rows.
     */
    async _createRankedResults(rows, text) {
        const results = [];
        const ranks = new Map(rows.map(({id}, rank) => [id, rank]));

        for (const {code, yomitanId} of LANGUAGES) {
            const dictionaries = this._dictionaries.filter(({sourceLanguage}) => sourceLanguage === code);
            const titles = new Set(dictionaries.map(({title}) => title));
            const entries = rows.filter(({dictionary}) => titles.has(dictionary)).map(createTermEntry);
            if (entries.length === 0) { continue; }

            const translator = new Translator(new FixedTerms(this._bridge, entries));
            const options = {...createFindTermsOptions(yomitanId, dictionaries), deinflect: false};
            const {dictionaryEntries} = await translator.findTerms('group', text, options);
            results.push(...dictionaryEntries.map((entry) => ({entry, language: code})));
        }

        const rank = ({entry}) => Math.min(...entry.definitions.map(({id}) => ranks.get(id)));
        return results.sort((a, b) => rank(a) - rank(b));
    }
}

/**
 * Puts the text on one line and drops quotes, brackets and dashes before its first word.
 *
 * @param {string} text
 */
function normalizeText(text) {
    // text from PDFs and macOS often has "й" as two characters; the app stores it as one
    return text.normalize('NFC').replace(/^[^\p{Letter}\p{Number}]+/u, '').replace(/\s+/gu, ' ').trim().slice(0, MAX_TEXT_LENGTH);
}

/** Yomitan's default options, with its recommended word-by-word scanning for these languages. */
function createFindTermsOptions(language, dictionaries) {
    return {
        matchType: 'exact',
        deinflect: true,
        primaryReading: '',
        mainDictionary: '',
        sortFrequencyDictionary: null,
        sortFrequencyDictionaryOrder: 'descending',
        removeNonJapaneseCharacters: false,
        searchResolution: 'word',
        textReplacements: [null],
        enabledDictionaryMap: createEnabledDictionaryMap(dictionaries),
        excludeDictionaryDefinitions: null,
        language,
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
