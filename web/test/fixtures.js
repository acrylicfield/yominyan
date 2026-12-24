let nextId = 1;

/** A `definitions` item as structured content: one list item per sense. */
export function senses(...texts) {
    return {
        type: 'structured-content',
        content: {tag: 'ol', data: {content: 'glosses'}, content: texts.map((text) => ({tag: 'li', content: text}))},
    };
}

/** A term row as the app's database returns it. */
export function term(expression, definitions, fields = {}) {
    return {
        expression,
        reading: expression,
        definitions,
        definitionTags: '',
        termTags: '',
        rules: '',
        score: 0,
        sequence: 0,
        id: nextId++,
        ...fields,
    };
}

/** A row that says `form` is a form of `lemma`. */
export function formOf(form, lemma, rules, fields = {}) {
    return term(form, [[lemma, rules]], {definitionTags: 'non-lemma', ...fields});
}

export const RUSSIAN_SLOVAK = {
    title: 'Dictionary ru-sk',
    revision: '1',
    sourceLanguage: 'ru',
    targetLanguage: 'sk',
    styles: 'ol[data-sc-content="glosses"] { color: rgb(1, 2, 3); }',
    terms: [
        term('книга', [senses('kniha')], {reading: 'кни́га', definitionTags: 'ж'}),
        term('молоко', [senses('mlieko')], {reading: 'молоко́'}),
        term('ёлка', [senses('jedlička, vianočný stromček')]),
        term('в конце концов', [senses('nakoniec, koniec koncov')]),
        term('в', [senses('v, vo')]),
        term('книжный', [senses('knižný', 'týkajúci sa kníh')]),
    ],
    tags: [{name: 'ж', category: 'partOfSpeech', order: 0, notes: 'ženský rod', score: 0}],
    termMeta: [{term: 'книга', mode: 'freq', data: 123}],
};

export const WIKTIONARY_RU_EN = {
    title: 'wty-ru-en',
    revision: '1',
    sourceLanguage: 'ru',
    targetLanguage: 'en',
    terms: [
        term('книга', [senses('book', 'volume, tome')], {reading: 'кни́га'}),
        formOf('книгами', 'книга', ['instrumental plural'], {reading: 'кни́гами'}),
    ],
};

export const SLOVAK_RUSSIAN = {
    title: 'Dictionary sk-ru',
    revision: '1',
    sourceLanguage: 'sk',
    targetLanguage: 'ru',
    terms: [term('kniha', [senses('кни́га')], {definitionTags: 'ž'})],
};

export const SK_FORMS = {
    title: 'sk forms',
    revision: '1',
    sourceLanguage: 'sk',
    targetLanguage: 'sk',
    terms: [formOf('knihami', 'kniha', ['ins', 'pl'])],
};

/**
 * An in-memory stand-in for the app side of the bridge (ResultsBridge.kt). Its reverse search
 * finds rows that contain a form as a substring, in database order; ranking is Kotlin's job.
 */
export class FakeNativeBridge {
    constructor(dictionaries) {
        this.dictionaries = dictionaries;
        this.settings = {theme: 'light', backgroundColor: '#fafafa', fontSize: 16};
        this.customCss = '';
        this.calls = [];
        this.openedQueries = [];
        this.openedDictionaries = 0;
        this.heights = [];
        this.errors = [];

        // the page calls these detached from the object's class, like the methods Android injects
        this.findTermsBulk = this._respond('findTermsBulk', ({terms, dictionaries}) => this._findTerms(terms, dictionaries));
        this.findTermsExactBulk = this._respond('findTermsExactBulk', () => []);
        this.findTermsBySequenceBulk = this._respond('findTermsBySequenceBulk', () => []);
        this.findTermMetaBulk = this._respond('findTermMetaBulk', ({terms, dictionaries}) => this._select(dictionaries)
            .flatMap(({title, termMeta = []}) => termMeta.map((meta) => ({...meta, dictionary: title, index: terms.indexOf(meta.term)})))
            .filter(({index}) => index >= 0));
        this.findTagMetaBulk = this._respond('findTagMetaBulk', ({items}) => items.flatMap(({query, dictionary}, index) => {
            const tag = this._select([dictionary]).flatMap(({tags = []}) => tags).find(({name}) => name === query);
            return tag ? [{index, dictionary, ...tag}] : [];
        }));
        this.reverseSearch = this._respond('reverseSearch', ({forms, dictionaries}) => this._select(dictionaries)
            .flatMap(({title, terms}) => terms.map((row) => ({...row, dictionary: title})))
            .filter(({definitions}) => forms.some((form) => JSON.stringify(definitions).includes(form)))
            .map((row) => toRow(row, 0, 'term')));
    }

    getSettings() { return JSON.stringify(this.settings); }

    getCustomCss() { return this.customCss; }

    getDictionaryInfo() {
        return JSON.stringify(this.dictionaries.map(({title, revision, styles, terms, termMeta = []}) => (
            {title, revision, styles, counts: {terms: {total: terms.length}, termMeta: {freq: termMeta.length}}}
        )));
    }

    getEnabledDictionaries() { return JSON.stringify(this.dictionaries.map(({title, sourceLanguage, targetLanguage}) => ({title, sourceLanguage, targetLanguage}))); }

    openQuery(query) { this.openedQueries.push(query); }

    openDictionaries() { ++this.openedDictionaries; }

    onResultsHeight(height) { this.heights.push(height); }

    log(message) { this.errors.push(message); }

    _respond(method, handler) {
        return (request) => {
            this.calls.push(method);
            return JSON.stringify(handler(JSON.parse(request)));
        };
    }

    _select(titles) {
        return this.dictionaries.filter(({title}) => titles.includes(title));
    }

    _findTerms(terms, titles) {
        const rows = this._select(titles).flatMap(({title, terms: entries}) => entries.map((row) => ({...row, dictionary: title})));
        return terms.flatMap((text, index) => [
            ...rows.filter(({expression}) => expression === text).map((row) => toRow(row, index, 'term')),
            ...rows.filter(({reading}) => reading === text).map((row) => toRow(row, index, 'reading')),
        ]);
    }
}

function toRow({expression, ...row}, index, matchSource) {
    return {...row, term: expression, index, matchSource};
}
