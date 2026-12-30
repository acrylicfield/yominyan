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

export const JAPANESE_ENGLISH = {
    title: 'ja-en',
    revision: '1',
    sourceLanguage: 'ja',
    targetLanguage: 'en',
    terms: [
        term('食べる', ['to eat'], {reading: 'たべる', rules: 'v1'}),
        term('食', ['food'], {reading: 'しょく'}),
        term('猫', ['cat'], {reading: 'ねこ'}),
        term('ど', ['degree']),
        term('コーヒー', ['coffee']),
        term('大学', ['university'], {reading: 'だいがく'}),
    ],
    termMeta: [{term: '猫', mode: 'pitch', data: {reading: 'ねこ', pitches: [{position: 1}]}}],
};

export const KANJI_ENGLISH = {
    title: 'KANJIDIC',
    revision: '1',
    sourceLanguage: 'ja',
    targetLanguage: 'en',
    terms: [],
    kanji: [
        {character: '猫', onyomi: 'ビョウ', kunyomi: 'ねこ', tags: 'jouyou', definitions: ['cat'], stats: {strokes: '11'}},
        {character: '食', onyomi: 'ショク ジキ', kunyomi: 'く.う た.べる', tags: 'jouyou', definitions: ['eat', 'food'], stats: {strokes: '9'}},
    ],
    kanjiMeta: [{character: '猫', mode: 'freq', data: 1702}],
    tags: [
        {name: 'jouyou', category: 'frequent', order: 0, notes: 'in common use', score: 0},
        {name: 'strokes', category: 'misc', order: 0, notes: 'Stroke count', score: 0},
    ],
};

export const CHINESE_ENGLISH = {
    title: 'zh-en',
    revision: '1',
    sourceLanguage: 'zh',
    targetLanguage: 'en',
    terms: [term('大学', ['college'], {reading: 'dàxué'}), term('学', ['to learn'], {reading: 'xué'})],
};

export const KOREAN_ENGLISH = {
    title: 'ko-en',
    revision: '1',
    sourceLanguage: 'ko',
    targetLanguage: 'en',
    terms: [term('읽다', ['to read'], {rules: 'v'}), term('책', ['book'])],
};

/**
 * An in-memory stand-in for the app side of the bridge (ResultsBridge.kt). Its reverse search
 * finds rows that contain a form as a substring, in database order; ranking is Kotlin's job.
 */
export class FakeNativeBridge {
    constructor(dictionaries) {
        this.dictionaries = dictionaries;
        this.settings = {theme: 'light', backgroundColor: '#fafafa', primaryColor: '#8b4a61', fontSize: 16, findsSimilarWords: true};
        this.customCss = '';
        this.calls = [];
        this.openedQueries = [];
        this.copied = [];
        this.openedDictionaries = 0;
        this.resultReports = 0;
        this.errors = [];

        /** answers the page's requests; a test can replace it. Returns null without a connection. */
        this.respond = () => null;
        /** voices the phone has */
        this.voices = ['zh-CN', 'ja', 'sk'];
        this.requests = [];
        this.spoken = [];

        // the page calls these detached from the object's class, like the methods Android injects
        this.findTermsBulk = this._respond('findTermsBulk', ({terms, dictionaries}) => this._findTerms(terms, dictionaries));
        this.findTermsExactBulk = this._respond('findTermsExactBulk', () => []);
        this.findTermsBySequenceBulk = this._respond('findTermsBySequenceBulk', () => []);
        this.findTermMetaBulk = this._respond('findTermMetaBulk', ({terms, dictionaries}) => this._select(dictionaries)
            .flatMap(({title, termMeta = []}) => termMeta.map((meta) => ({...meta, dictionary: title, index: terms.indexOf(meta.term)})))
            .filter(({index}) => index >= 0));
        this.findKanjiBulk = this._respond('findKanjiBulk', (request) => this._findByCharacter('kanji', request));
        this.findKanjiMetaBulk = this._respond('findKanjiMetaBulk', (request) => this._findByCharacter('kanjiMeta', request));
        this.findTagMetaBulk = this._respond('findTagMetaBulk', ({items}) => items.flatMap(({query, dictionary}, index) => {
            const tag = this._select([dictionary]).flatMap(({tags = []}) => tags).find(({name}) => name === query);
            return tag ? [{index, dictionary, ...tag}] : [];
        }));
        this.findKnownHeadwords = this._respond('findKnownHeadwords', ({terms, dictionaries, inReadings}) => count(terms, this._select(dictionaries)
            .map((dictionary) => new Set(dictionary.terms.flatMap(({expression, reading}) => (inReadings ? [expression, reading] : [expression]))))));
        // dictionaries from before the app stored accent-free keys have `hasUnaccentedKeys: false`
        this.findAccentedHeadwords = this._respond('findAccentedHeadwords', ({terms, dictionaries}) => {
            const headwords = this._select(dictionaries)
                .filter(({sourceLanguage, hasUnaccentedKeys = true}) => sourceLanguage === 'sk' && hasUnaccentedKeys)
                .flatMap((dictionary) => dictionary.terms.map(({expression}) => expression))
                .filter((headword) => removeAccents(headword) !== headword.toLowerCase());
            return terms.flatMap((key, index) => [...new Set(headwords)]
                .filter((headword) => removeAccents(headword) === key)
                .map((term) => ({index, term})));
        });
        this.findKnownWords = this._respond('findKnownWords', ({terms, dictionaries}) => count(terms, this._select(dictionaries)
            .flatMap((dictionary) => dictionary.terms.map(({definitions}) => new Set(getWords(definitions))))));
        this.reverseSearch = this._respond('reverseSearch', ({forms, dictionaries}) => this._select(dictionaries)
            .flatMap(({title, terms}) => terms.map((row) => ({...row, dictionary: title})))
            .filter(({definitions}) => forms.some((form) => JSON.stringify(definitions).includes(form)))
            .map((row) => toRow(row, 0, 'term')));
    }

    getSettings() { return JSON.stringify(this.settings); }

    getCustomCss() { return this.customCss; }

    getDictionaryInfo() {
        return JSON.stringify(this.dictionaries.map(({title, revision, styles, terms, termMeta = [], kanji = [], kanjiMeta = []}) => {
            const counts = {
                terms: {total: terms.length},
                termMeta: {freq: termMeta.length},
                kanji: {total: kanji.length},
                kanjiMeta: {freq: kanjiMeta.length},
            };
            return {title, revision, styles, counts};
        }));
    }

    getEnabledDictionaries() { return JSON.stringify(this.dictionaries.map(({title, sourceLanguage, targetLanguage}) => ({title, sourceLanguage, targetLanguage}))); }

    getDictionariesWithTermMeta() { return JSON.stringify(this.dictionaries.filter(({termMeta = []}) => termMeta.length > 0).map(({title}) => title)); }

    openQuery(query) { this.openedQueries.push(query); }

    copy(text) { this.copied.push(text); }

    openDictionaries() { ++this.openedDictionaries; }

    onResults() { ++this.resultReports; }

    log(message) { this.errors.push(message); }

    fetch(id, request) {
        this.requests.push(JSON.parse(request));
        this.finishRequest(id, this.respond(this.requests.at(-1)));
    }

    speak(id, request) {
        const {text, voice} = JSON.parse(request);
        const hasVoice = this.voices.includes(voice);
        if (hasVoice) { this.spoken.push(text); }
        this.finishRequest(id, hasVoice);
    }

    _respond(method, handler) {
        return (request) => {
            this.calls.push(method);
            return JSON.stringify(handler(JSON.parse(request)));
        };
    }

    _select(titles) {
        return this.dictionaries.filter(({title}) => titles.includes(title));
    }

    _findByCharacter(kind, {terms, dictionaries}) {
        return this._select(dictionaries)
            .flatMap((dictionary) => (dictionary[kind] ?? []).map((row) => ({...row, dictionary: dictionary.title, index: terms.indexOf(row.character)})))
            .filter(({index}) => index >= 0);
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

/** Counts in how many of the sets each of the terms occurs. */
function count(terms, sets) {
    return terms.map((term) => ({term, count: sets.filter((set) => set.has(term)).length})).filter((known) => known.count > 0);
}

/** The words of definitions as the app's full-text index stores them. */
function getWords(definitions) {
    return removeAccents(JSON.stringify(definitions)).match(/[\p{Letter}\p{Number}]+/gu);
}

/** What `fold` in Accents.kt does. */
function removeAccents(text) {
    return text.normalize('NFD').replace(/\p{Mark}/gu, '').toLowerCase();
}
