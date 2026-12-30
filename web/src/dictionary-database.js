/**
 * Yomitan's `DictionaryDatabase`, as far as `Translator` uses it, on top of the app's SQLite
 * database. Results have the shapes in `types/ext/dictionary-database.d.ts`; `index` is the
 * position of the requested item a row belongs to.
 */
export class DictionaryDatabase {
    /** @param {import('./bridge.js').Bridge} bridge */
    constructor(bridge) {
        this._bridge = bridge;
    }

    /**
     * Finds the entries whose term or reading is one of `terms`. Every match is an exact match.
     *
     * @param {string[]} terms
     * @param {{keys(): Iterable<string>}} dictionaries
     * @returns {Promise<import('dictionary-database').TermEntry[]>}
     */
    async findTermsBulk(terms, dictionaries) {
        // the app stores every headword composed; lemmas in form-of entries may not be
        const composedTerms = terms.map((term) => term.normalize('NFC'));
        const rows = this._query('findTermsBulk', {terms: composedTerms, dictionaries: [...dictionaries.keys()]});

        // a row can match through its term and its reading, or through two of the terms
        const visited = new Set();
        const uniqueRows = rows.filter(({id}) => !visited.has(id) && visited.add(id));
        return uniqueRows.map(createTermEntry);
    }

    /**
     * @param {import('dictionary-database').TermExactRequest[]} items
     * @param {{keys(): Iterable<string>}} dictionaries
     * @returns {Promise<import('dictionary-database').TermEntry[]>}
     */
    async findTermsExactBulk(items, dictionaries) {
        return this._query('findTermsExactBulk', {items, dictionaries: [...dictionaries.keys()]}).map(createTermEntry);
    }

    /**
     * @param {import('dictionary-database').DictionaryAndQueryRequest[]} items
     * @returns {Promise<import('dictionary-database').TermEntry[]>}
     */
    async findTermsBySequenceBulk(items) {
        return this._query('findTermsBySequenceBulk', {items}).map(createTermEntry);
    }

    /**
     * @param {string[]} terms
     * @param {{keys(): Iterable<string>}} dictionaries
     * @returns {Promise<import('dictionary-database').TermMeta[]>}
     */
    async findTermMetaBulk(terms, dictionaries) {
        const withMeta = this._bridge.getDictionariesWithTermMeta();
        return this._query('findTermMetaBulk', {terms, dictionaries: [...dictionaries.keys()].filter((title) => withMeta.has(title))});
    }

    /**
     * @param {import('dictionary-database').DictionaryAndQueryRequest[]} items
     * @returns {Promise<(import('dictionary-database').Tag|undefined)[]>} one tag per item
     */
    async findTagMetaBulk(items) {
        const tags = new Array(items.length);
        for (const {index, ...tag} of this._query('findTagMetaBulk', {items})) { tags[index] = tag; }
        return tags;
    }

    /** @returns {Promise<import('dictionary-importer').Summary[]>} */
    async getDictionaryInfo() {
        return this._bridge.getDictionaryInfo();
    }

    /**
     * @param {string[]} characters
     * @param {{keys(): Iterable<string>}} dictionaries
     * @returns {Promise<import('dictionary-database').KanjiEntry[]>}
     */
    async findKanjiBulk(characters, dictionaries) {
        const rows = this._query('findKanjiBulk', {terms: characters, dictionaries: [...dictionaries.keys()]});
        return rows.map((row) => ({
            ...row,
            onyomi: splitField(row.onyomi),
            kunyomi: splitField(row.kunyomi),
            tags: splitField(row.tags),
        }));
    }

    /**
     * @param {string[]} characters
     * @param {{keys(): Iterable<string>}} dictionaries
     * @returns {Promise<import('dictionary-database').KanjiMeta[]>}
     */
    async findKanjiMetaBulk(characters, dictionaries) {
        return this._query('findKanjiMetaBulk', {terms: characters, dictionaries: [...dictionaries.keys()]});
    }

    _query(method, request) {
        const {items = request.terms, dictionaries} = request;
        return items.length === 0 || dictionaries?.length === 0 ? [] : this._bridge.query(method, request);
    }
}

/** A database whose only terms are `entries`: every search for terms finds all of them. */
export class FixedTerms extends DictionaryDatabase {
    /**
     * @param {import('./bridge.js').Bridge} bridge
     * @param {import('dictionary-database').TermEntry[]} entries
     */
    constructor(bridge, entries) {
        super(bridge);
        this.entries = entries;
    }

    async findTermsBulk(terms) {
        // `Translator` also searches for the lemmas of form-of entries, of which there are none
        return terms.length === 0 ? [] : this.entries;
    }
}

/**
 * Turns a row from the app into the entry `Translator` expects.
 *
 * @param {object} row
 * @returns {import('dictionary-database').TermEntry}
 */
export function createTermEntry(row) {
    return {
        ...row,
        matchType: 'exact',
        definitionTags: splitField(row.definitionTags),
        termTags: splitField(row.termTags),
        rules: splitField(row.rules),
    };
}

/** @param {string} field */
function splitField(field) {
    return field.length > 0 ? field.split(' ') : [];
}
