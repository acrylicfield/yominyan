import {build} from 'esbuild';
import {JSDOM, VirtualConsole} from 'jsdom';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import {before, describe, it} from 'node:test';
import {options} from '../build.js';
import {
    CHINESE_ENGLISH, FakeNativeBridge, formOf, JAPANESE_ENGLISH, KANJI_ENGLISH, KOREAN_ENGLISH, RUSSIAN_SLOVAK, SLOVAK_RUSSIAN, senses, SK_FORMS,
    term, WIKTIONARY_RU_EN,
} from './fixtures.js';

const ALL_DICTIONARIES = [RUSSIAN_SLOVAK, WIKTIONARY_RU_EN, SLOVAK_RUSSIAN, SK_FORMS];

let html;
let script;

before(async () => {
    const {outputFiles} = await build({...options, entryPoints: {bundle: options.entryPoints.bundle}, write: false, minify: false});
    script = outputFiles[0].text;
    html = await readFile(new URL('../index.html', import.meta.url), 'utf8');
});

/** Loads the page as the app does, with the real bundle, and an in-memory database behind it. */
function openPage(dictionaries = ALL_DICTIONARIES, configure = () => {}) {
    const native = new FakeNativeBridge(dictionaries);
    configure(native);

    const errors = [];
    const virtualConsole = new VirtualConsole();
    virtualConsole.on('jsdomError', (error) => { errors.push(error); });
    const {window} = new JSDOM(html, {runScripts: 'outside-only', url: 'https://yominyan.test/', virtualConsole});
    window.scrollTo = () => {};
    window.MessageChannel = MessageChannel;
    // jsdom has no layout, so no entry ever comes near the screen
    window.IntersectionObserver = class {
        observe() {}

        unobserve() {}

        disconnect() {}
    };
    window.CSS = {escape: (text) => text};
    // jsdom has no network and plays nothing
    window.Response = Response;
    const played = [];
    window.Audio = class {
        pause() {}

        async play() { played.push(this.src); }
    };
    window.YominyanBridge = native;
    window.eval(script);
    native.finishRequest = (id, result) => { setTimeout(() => { window.yominyan.finishRequest(id, result); }, 0); };

    const {document} = window;
    const texts = (selector, root = document) => [...root.querySelectorAll(selector)].map(({textContent}) => textContent);
    return {
        window,
        document,
        native,
        texts,
        /** the recordings played, as data URLs */
        played,
        /** taps an entry's audio button and waits until it can be tapped again */
        async playAudio(entry = 0) {
            const button = document.querySelectorAll('.entry .actions [data-action=play-audio]')[entry];
            button.click();
            while (button.disabled) { await new Promise((resolve) => { setTimeout(resolve, 1); }); }
        },
        async lookup(text, direction = 'auto') {
            await window.yominyan.lookup(text, direction);
            assert.deepEqual([...errors, ...native.errors], []);
        },
        /** the headwords in a section, without their stress-mark readings */
        headwords: (section) => [...document.querySelectorAll(`#${section} .headword-term`)].map((node) => {
            const copy = node.cloneNode(true);
            for (const reading of copy.querySelectorAll('rt')) { reading.remove(); }
            return copy.textContent;
        }),
    };
}

describe('lookup from Russian', () => {
    it('shows the lemma from every dictionary with its inflection when the text is an inflected form', async () => {
        const page = openPage();

        await page.lookup('книгами');

        assert.deepEqual(page.headwords('dictionary-entries'), ['книга']);
        assert.deepEqual(page.texts('.definition-item .gloss-content li'), ['kniha', 'book', 'volume, tome']);
        assert.deepEqual(page.texts('.inflection'), ['instrumental plural']);
        assert.deepEqual(page.texts('.definition-tag-list .tag[data-category=dictionary]'), ['Dictionary ru-sk', 'wty-ru-en']);
        assert.equal(page.document.getElementById('found-in-definitions').hidden, true);
    });

    for (const [text, headword] of [['Ёлка', 'ёлка'], ['моло́ко', 'молоко'], ['МОЛОКО', 'молоко'], ['«книга»', 'книга'], ['книжный'.normalize('NFD'), 'книжный']]) {
        it(`finds ${headword} when the text is ${text} (${text.length} characters)`, async () => {
            const page = openPage();

            await page.lookup(text);

            assert.deepEqual(page.headwords('dictionary-entries'), [headword]);
        });
    }

    it('puts the longest match first when the text is a phrase', async () => {
        const page = openPage();

        await page.lookup('в  конце\nконцов, сказал он');

        assert.deepEqual(page.headwords('dictionary-entries'), ['в конце концов', 'в']);
    });

    it('shows frequencies and tag categories from the database', async () => {
        const page = openPage();

        await page.lookup('книга');

        // Yomitan adds a second, hidden group with the average
        assert.equal(page.texts('.frequency-value-list')[0], '123');
        assert.equal(page.document.querySelector('.tag[data-details="ženský rod"]')?.dataset.category, 'partOfSpeech');
    });

    it('asks the database once per translator query, however long the text is', async () => {
        const page = openPage();

        await page.lookup('книгами на самой верхней полке мы накрыли весь этот большой стол');

        // one query for the text's words and one for the lemmas their forms point to
        assert.equal(page.native.calls.filter((method) => method === 'findTermsBulk').length, 2);
    });
});

describe('lookup to Russian', () => {
    it('shows headword matches, then highlighted definition matches', async () => {
        const page = openPage();

        await page.lookup('kniha');

        assert.deepEqual(page.headwords('dictionary-entries'), ['kniha']);
        assert.deepEqual(page.headwords('definition-matches'), ['книга']);
        assert.deepEqual(page.texts('#definition-matches mark'), ['kniha']);
        assert.equal(page.document.querySelectorAll('#dictionary-entries mark').length, 0);
        assert.equal(page.document.getElementById('found-in-definitions').hidden, false);
    });

    it('searches definitions for the base form when the text is an English plural', async () => {
        const page = openPage();

        await page.lookup('books');

        assert.deepEqual(page.headwords('definition-matches'), ['книга']);
        assert.deepEqual(page.texts('#definition-matches mark'), ['book']);
    });

    it('uses the lemma from a Slovak forms dictionary for headwords and definitions', async () => {
        const page = openPage();

        await page.lookup('knihami');

        assert.deepEqual(page.headwords('dictionary-entries'), ['kniha']);
        assert.deepEqual(page.texts('#dictionary-entries .inflection'), ['ins', 'pl']);
        assert.deepEqual(page.headwords('definition-matches'), ['книга']);
    });

    it('keeps the order of the search results, across dictionaries and languages', async () => {
        const first = {...WIKTIONARY_RU_EN, title: 'first', terms: [term('ящик', [senses('box')]), term('бокс', [senses('box')])]};
        const second = {...WIKTIONARY_RU_EN, title: 'second', terms: [term('абак', [senses('box')])]};
        const page = openPage([first, second]);

        await page.lookup('box');

        assert.deepEqual(page.headwords('definition-matches'), ['ящик', 'бокс', 'абак']);
    });

    it('marks words despite case and diacritics, and only whole words', async () => {
        const page = openPage([{...RUSSIAN_SLOVAK, terms: [term('читать', [senses('Čítať knihu, čítať, prečítať')])]}]);
        page.native.reverseSearch = () => JSON.stringify([{...RUSSIAN_SLOVAK, id: 1, term: 'читать', reading: 'читать', definitions: [senses('Čítať knihu, čítať, prečítať')], definitionTags: '', termTags: '', rules: '', score: 0, sequence: 0, index: 0, matchSource: 'term', dictionary: RUSSIAN_SLOVAK.title}]);

        await page.lookup('citat');

        assert.deepEqual(page.texts('mark'), ['Čítať', 'čítať']);
    });

    describe('translations that the search in definitions puts first', () => {
        /** Looks the text up and returns the translations of each search in definitions. */
        async function getPassedTranslations(dictionaries, text) {
            const page = openPage(dictionaries);
            const {reverseSearch} = page.native;
            const passed = [];
            page.native.reverseSearch = (request) => {
                passed.push(JSON.parse(request).translations);
                return reverseSearch(request);
            };
            await page.lookup(text);
            return passed;
        }
        const slovak = (word, ...definitions) => ({...SLOVAK_RUSSIAN, terms: [term(word, definitions)]});

        it('are those of the headword entries, in their order, without stress marks', async () => {
            const dictionaries = [
                {...RUSSIAN_SLOVAK, terms: [term('большой', [senses('veľký')])]},
                slovak('veľký', senses('(rozmer) большо́й, вели́кий', 'большо́й; чёрный (a, b)')),
                {...SK_FORMS, terms: [formOf('veľká', 'veľký', ['fem'])]},
            ];

            assert.deepEqual(await getPassedTranslations(dictionaries, 'veľká'), [['большой', 'великий', 'чёрный']]);
            assert.deepEqual(await getPassedTranslations(dictionaries, 'velka'), [['большой', 'великий', 'чёрный']]);
        });

        it('leave out examples, idioms, notes, tags and text in the language of the headword', async () => {
            const definition = {type: 'structured-content', content: [
                {tag: 'div', data: {content: 'tags'}, content: 'кн.'},
                {tag: 'ol', lang: 'ru', content: {tag: 'li', content: [
                    {tag: 'span', lang: 'sk', content: 'kniha'},
                    ' кни́га',
                    {tag: 'details', content: [{tag: 'summary', content: '1 example'}, 'приме́р']},
                    {tag: 'div', data: {content: 'example-sentence'}, content: 'предложе́ние'},
                ]}},
            ]};

            assert.deepEqual(await getPassedTranslations([RUSSIAN_SLOVAK, slovak('kniha', definition)], 'kniha'), [['книга']]);
        });

        it('include both words of a pair and both spellings of a word with an optional part', async () => {
            const definition = '(niesť) (по)нести́ (что), покупа́ть/купи́ть, слу́шай(те)';

            assert.deepEqual(
                await getPassedTranslations([RUSSIAN_SLOVAK, slovak('niesť', definition)], 'niesť'),
                [['нести', 'понести', 'покупать', 'купить', 'слушай', 'слушайте']],
            );
        });

        it('come with and without the usage labels in front of them', async () => {
            const english = {title: 'en-ru', revision: '1', sourceLanguage: 'en', targetLanguage: 'ru', terms: [
                term('oak', [senses('бот. дуб', 'исч., сленг срок', 'исч. и неисч. (редко) вре́мя', 'мн. ч. дубы', 'сленговый', 'перен.')]),
            ]};

            assert.deepEqual(await getPassedTranslations([english, WIKTIONARY_RU_EN], 'oak'), [[
                'бот. дуб', 'дуб', 'исч.', 'сленг срок', 'срок', 'исч. и неисч. время', 'время', 'мн. ч. дубы', 'дубы', 'сленговый', 'перен.',
            ]]);
        });

        it('follow the order of the page when words of two languages match', async () => {
            const english = {title: 'en-ru', revision: '1', sourceLanguage: 'en', targetLanguage: 'ru', terms: [term('pat', ['хлопок'])]};

            assert.deepEqual(await getPassedTranslations([english, slovak('pat', 'пат'), RUSSIAN_SLOVAK], 'pat'), [['хлопок', 'пат']]);
        });

        it('include those of similar words that were found after an exact match in definitions', async () => {
            const russian = {...RUSSIAN_SLOVAK, terms: [term('читать', [senses('citat')])]};
            const dictionaries = [russian, {...slovak('čítať', 'чита́ть'), hasUnaccentedKeys: false}];

            assert.deepEqual(await getPassedTranslations(dictionaries, 'citat'), [[], ['читать']]);
        });

        it('are none when no headword matches', async () => {
            assert.deepEqual(await getPassedTranslations([RUSSIAN_SLOVAK], 'kniha'), [[]]);
        });
    });

    it('unfolds a section when it holds the only matches', async () => {
        const examples = {type: 'structured-content', content: {tag: 'details', content: [{tag: 'summary', content: '1 example'}, 'zaujímavá kniha']}};
        const page = openPage([{...RUSSIAN_SLOVAK, terms: [term('интересный', [examples])]}]);

        await page.lookup('kniha');

        assert.equal(page.document.querySelector('#definition-matches details').open, true);
    });
});

describe('lookup from Japanese, Chinese and Korean', () => {
    const EAST_ASIAN_DICTIONARIES = [JAPANESE_ENGLISH, KANJI_ENGLISH, CHINESE_ENGLISH, KOREAN_ENGLISH];

    it('shows the dictionary form with its inflections and furigana when a Japanese verb is inflected', async () => {
        const page = openPage(EAST_ASIAN_DICTIONARIES);

        await page.lookup('食べませんでした。');

        assert.deepEqual(page.headwords('dictionary-entries'), ['食べる', '食']);
        assert.deepEqual(page.texts('.entry:first-child .headword-term rt'), ['た']);
        assert.deepEqual(page.texts('.entry:first-child .inflection'), ['-ます', 'negative', '-た']);
    });

    for (const [text, headword] of [['ねこ', '猫'], ['ネコ', '猫'], ['ｺｰﾋｰ', 'コーヒー'], ['neko', '猫']]) {
        it(`finds ${headword} when the text is ${text}`, async () => {
            const page = openPage([JAPANESE_ENGLISH]);

            await page.lookup(text);

            assert.deepEqual(page.headwords('dictionary-entries'), [headword]);
        });
    }

    it('shows the pitch accent', async () => {
        const page = openPage([JAPANESE_ENGLISH]);

        await page.lookup('猫');

        assert.equal(page.document.querySelector('.pronunciation-downstep-notation-number')?.textContent, '1');
    });

    it('shows the pitch accent of a dictionary that was imported again with pitches', async () => {
        const page = openPage([{...JAPANESE_ENGLISH, termMeta: []}]);
        await page.lookup('猫');
        const before = page.document.querySelector('.pronunciation-downstep-notation-number');

        page.native.dictionaries = [JAPANESE_ENGLISH];
        page.window.yominyan.refresh();
        await page.lookup('猫');

        assert.equal(before, null);
        assert.equal(page.document.querySelector('.pronunciation-downstep-notation-number')?.textContent, '1');
    });

    it('finds a Japanese word by an English definition, without the syllable the text starts with', async () => {
        const page = openPage([JAPANESE_ENGLISH]);
        await page.lookup('university');
        const byDefinition = page.headwords('definition-matches');

        await page.lookup('dog');

        assert.deepEqual(byDefinition, ['大学']);
        // "do" is ど
        assert.deepEqual(page.headwords('dictionary-entries'), []);
    });

    it('scans letters of a Latin text as Japanese when that direction is chosen', async () => {
        const page = openPage([JAPANESE_ENGLISH]);

        await page.lookup('nekoda', 'fromJapanese');

        assert.deepEqual(page.headwords('dictionary-entries'), ['猫']);
    });

    it('shows Japanese and Chinese entries for a text that can be either', async () => {
        const page = openPage(EAST_ASIAN_DICTIONARIES);

        await page.lookup('大学');
        const either = page.texts('.definition-item .gloss-content');
        await page.lookup('大学で');
        const withKana = page.texts('.definition-item .gloss-content');
        await page.lookup('大学', 'fromChinese');

        assert.deepEqual(either, ['university', 'college']);
        assert.deepEqual(withKana, ['university']);
        assert.deepEqual(page.texts('.definition-item .gloss-content'), ['college']);
    });

    for (const [text, dictionary] of [
        ['AA制', CHINESE_ENGLISH],
        ['卡拉OK', CHINESE_ENGLISH],
        ['T恤', CHINESE_ENGLISH],
        ['〇', CHINESE_ENGLISH],
        ['CD屋', JAPANESE_ENGLISH],
    ]) {
        it(`finds ${text}, which has few or no East Asian letters`, async () => {
            const page = openPage([{...dictionary, terms: [term(text, ['meaning'])]}]);

            await page.lookup(text);

            assert.deepEqual(page.headwords('dictionary-entries'), [text]);
            assert.equal(page.document.getElementById('similar-words').hidden, true);
        });
    }

    for (const [text, expression, reading] of [
        ['nǐ hǎo', '你好', 'nǐ hǎo'],
        ['nǐ hǎo', '你好', 'nǐhǎo'],
        ['Nǐ hǎo', '你好', 'nǐhǎo'],
        ['běijīng', '北京', 'Běijīng'],
        ['Xī Ān', '西安', 'Xī\'ān'],
        ['nǚ’ér', '女儿', 'nǚ\'ér'],
    ]) {
        it(`finds ${expression} by ${text} when the dictionary writes ${reading}, without similar words`, async () => {
            const page = openPage([{...CHINESE_ENGLISH, terms: [term(expression, ['meaning'], {reading}), term('呢', ['ni (particle)'])]}]);

            await page.lookup(text);

            assert.deepEqual(page.headwords('dictionary-entries'), [expression]);
            assert.deepEqual(page.headwords('definition-matches'), []);
            assert.equal(page.document.getElementById('similar-words').hidden, true);
        });
    }

    const HELLO = {...CHINESE_ENGLISH, terms: [
        term('你好', ['hello'], {reading: 'nǐhǎo'}),
        term('你', ['you'], {reading: 'nǐ'}),
        term('一点儿', ['a bit'], {reading: 'yīdiǎnr'}),
        term('西安', ['Xi\'an'], {reading: 'Xī\'ān'}),
        term('先', ['first'], {reading: 'xiān'}),
        term('绿茶', ['green tea'], {reading: 'lǜchá'}),
    ]};
    for (const [text, expressions] of [
        ['nihao', ['你好']],
        ['ni hao', ['你好']],
        ['NiHao', ['你好']],
        ['ni3hao3', ['你好']],
        ['ni3 hao3', ['你好']],
        ['ni3', ['你']],
        ['ni4', []],
        ['yidianr', ['一点儿']],
        ['yi1 dian3 r5', ['一点儿']],
        ['xian', ['西安']],
        ['lvcha', ['绿茶']],
        ['lücha', ['绿茶']],
        ['lu:4cha2', ['绿茶']],
    ]) {
        it(`finds ${expressions.join(', ') || 'nothing'} when the pinyin ${text} has no tone marks`, async () => {
            const page = openPage([HELLO]);

            await page.lookup(text);

            assert.deepEqual(page.headwords('dictionary-entries'), expressions);
        });
    }

    it('finds a single syllable without a tone only when Chinese is chosen', async () => {
        const page = openPage([HELLO]);

        await page.lookup('ni');
        const automatic = page.headwords('dictionary-entries');
        await page.lookup('ni', 'fromChinese');

        assert.deepEqual(automatic, []);
        assert.deepEqual(page.headwords('dictionary-entries'), ['你']);
    });

    it('finds pinyin before punctuation, and guesses no misread word for pinyin the dictionary lacks', async () => {
        const page = openPage([{...HELLO, terms: [...HELLO.terms, term('鸟', ['pinyou bird'])]}]);

        await page.lookup('Nǐ hǎo!');
        const withPunctuation = page.headwords('dictionary-entries');
        await page.lookup('pengyou');

        assert.deepEqual(withPunctuation, ['你好']);
        assert.equal(page.document.getElementById('no-results').hidden, false);
    });

    for (const [text, expression] of [['2023年的时候', '年'], ['HSK 考试', '考试'], ['3D打印', '3D打印']]) {
        it(`finds ${expression} in ${text}, which starts with something else than Chinese`, async () => {
            const terms = [term('年', ['year'], {reading: 'nián'}), term('考试', ['exam'], {reading: 'kǎoshì'}), term('3D打印', ['to 3D print'])];
            const page = openPage([{...CHINESE_ENGLISH, terms}]);

            await page.lookup(text);

            assert.deepEqual(page.headwords('dictionary-entries'), [expression]);
        });
    }

    it('finds Chinese words by an English one also when Chinese is chosen, without those of other languages', async () => {
        const page = openPage([CHINESE_ENGLISH, {...KOREAN_ENGLISH, terms: [term('대학', ['college'])]}]);

        await page.lookup('college', 'fromChinese');

        assert.deepEqual(page.headwords('definition-matches'), ['大学']);
    });

    it('does not ask for dictionaries when it finds a romanized word in a monolingual one', async () => {
        const page = openPage([{...CHINESE_ENGLISH, targetLanguage: 'zh', terms: [term('你好', ['问候'], {reading: 'nǐhǎo'})]}]);

        await page.lookup('nǐ hǎo');

        assert.deepEqual(page.headwords('dictionary-entries'), ['你好']);
        assert.equal(page.document.getElementById('no-dictionaries').hidden, true);
    });

    it('shows the whole word before its first syllable for pinyin, when Chinese is chosen', async () => {
        const page = openPage([{...CHINESE_ENGLISH, terms: [term('你', ['you'], {reading: 'nǐ'}), term('你好', ['hello'], {reading: 'nǐhǎo'})]}]);

        await page.lookup('nǐ hǎo', 'fromChinese');

        assert.deepEqual(page.headwords('dictionary-entries'), ['你好', '你']);
    });

    it('finds a Chinese word by an English one, in definitions and as a headword', async () => {
        const page = openPage([
            {...CHINESE_ENGLISH, terms: [term('书', ['book'], {reading: 'shū'})]},
            {title: 'en-zh', revision: '1', sourceLanguage: 'en', targetLanguage: 'zh', terms: [term('book', ['书'], {rules: 'n'})]},
        ]);

        await page.lookup('books');

        assert.deepEqual(page.headwords('dictionary-entries'), ['book']);
        assert.deepEqual(page.headwords('definition-matches'), ['书']);
    });

    it('finds the dictionary form of an inflected Korean verb', async () => {
        const page = openPage(EAST_ASIAN_DICTIONARIES);

        await page.lookup('읽었어요');

        assert.deepEqual(page.headwords('dictionary-entries'), ['읽다']);
    });

    it('shows the entry of a kanji dictionary below the words when the text is one character', async () => {
        const page = openPage(EAST_ASIAN_DICTIONARIES);

        await page.lookup('猫');

        assert.deepEqual(page.headwords('dictionary-entries'), ['猫']);
        assert.deepEqual(page.texts('.kanji-glyph'), ['猫']);
        assert.deepEqual(page.texts('.kanji-gloss-content'), ['cat']);
        assert.deepEqual(page.texts('.kanji-reading'), ['ビョウ', 'ねこ']);
        assert.deepEqual(page.texts('.kanji-statistics .kanji-info-table-item-value'), ['11']);
        assert.equal(page.texts('.kanji-entry .frequency-value-list')[0], '1702');
    });

    it('describes the characters when no dictionary has the word', async () => {
        const page = openPage([KANJI_ENGLISH]);

        await page.lookup('食猫');

        assert.deepEqual(page.texts('.kanji-glyph'), ['食', '猫']);
        assert.equal(page.document.getElementById('no-results').hidden, true);
    });
});

describe('tapping a headword', () => {
    /** A page whose clock only moves with `advance`, and where a text's place on the screen is known. */
    async function openTapPage(dictionaries, text) {
        const page = openPage(dictionaries);
        await page.lookup(text);

        const {window, document} = page;
        let now = 0;
        const timers = new Map();
        window.setTimeout = (callback, delay) => {
            const id = timers.size + 1;
            timers.set(id, {callback, time: now + delay});
            return id;
        };
        window.clearTimeout = (id) => { if (timers.has(id)) { timers.get(id).time = Infinity; } };

        // jsdom has no layout: every letter is 10 pixels wide, in the order of the document
        window.Range.prototype.getBoundingClientRect = function() {
            const before = document.createRange();
            before.setStart(this.startContainer.parentElement.closest('.headword-term, .kanji-glyph'), 0);
            before.setEnd(this.startContainer, 0);
            const left = before.toString().length * 10;
            return {left, right: left + this.toString().length * 10, top: 0, bottom: 20};
        };

        return {
            ...page,
            advance(milliseconds) {
                now += milliseconds;
                for (const timer of timers.values()) {
                    if (timer.time > now) { continue; }
                    timer.time = Infinity;
                    timer.callback();
                }
            },
            tap: (selector) => { document.querySelector(selector).click(); },
            doubleTap(selector) {
                document.querySelector(selector).click();
                document.querySelector(selector).click();
            },
            /** from where to where each part of the flash reaches */
            flashes: () => [...document.querySelectorAll('.copy-flash')].map(({style}) => {
                const left = Number.parseFloat(style.left);
                return [left, left + Number.parseFloat(style.width)];
            }),
        };
    }

    const EAST_ASIAN_DICTIONARIES = [JAPANESE_ENGLISH, KANJI_ENGLISH, CHINESE_ENGLISH];

    it('copies the large word as written, and the small one with its stress mark', async () => {
        const page = await openTapPage([RUSSIAN_SLOVAK], 'книга');

        page.doubleTap('.headword-term ruby');
        const flashesOfWord = page.flashes();
        page.doubleTap('.headword-term rt');

        assert.deepEqual(page.native.copied, ['книга', 'кни́га']);
        assert.deepEqual(flashesOfWord, [[0, 50]]);
        // a small word's flash reaches 4 pixels beyond it
        assert.deepEqual(page.flashes(), [[46, 114]]);
    });

    it('copies a word without a small one above it', async () => {
        const page = await openTapPage([SLOVAK_RUSSIAN], 'kniha');

        page.doubleTap('.headword-term');

        assert.deepEqual(page.native.copied, ['kniha']);
    });

    it('copies words that were found in definitions', async () => {
        const page = await openTapPage([RUSSIAN_SLOVAK], 'kniha');

        page.doubleTap('#definition-matches .headword-term ruby');
        page.doubleTap('#definition-matches .headword-term rt');

        assert.deepEqual(page.native.copied, ['книга', 'кни́га']);
    });

    it('copies the whole Japanese word, or its full reading, when one part is double-tapped', async () => {
        const word = {...JAPANESE_ENGLISH, terms: [term('取り引き', ['trade'], {reading: 'とりひき'})]};
        const page = await openTapPage([word], '取り引き');

        page.doubleTap('.headword-kanji-link');
        const flashesOfWord = page.flashes();
        page.doubleTap('.headword-term rt');
        page.advance(1000);

        assert.deepEqual(page.native.copied, ['取り引き', 'とりひき']);
        // 取 と り 引 ひ き
        assert.deepEqual(flashesOfWord, [[0, 60]]);
        assert.deepEqual(page.flashes(), [[6, 24], [36, 54]]);
        assert.deepEqual(page.native.openedQueries, []);
    });

    it('copies the large character of a kanji entry', async () => {
        const page = await openTapPage([KANJI_ENGLISH], '猫');

        page.doubleTap('.kanji-glyph');

        assert.deepEqual(page.native.copied, ['猫']);
        assert.equal(page.flashes().length, 1);
    });

    it('looks up a character 300 ms after a single tap', async () => {
        const page = await openTapPage(EAST_ASIAN_DICTIONARIES, '食べる');

        page.tap('.headword-kanji-link');
        page.advance(299);
        const queriesBefore = [...page.native.openedQueries];
        page.advance(1);

        assert.deepEqual(queriesBefore, []);
        assert.deepEqual(page.native.openedQueries, ['食']);
        assert.deepEqual(page.native.copied, []);
    });

    it('copies nothing when the second tap is late or on the other word', async () => {
        const page = await openTapPage([RUSSIAN_SLOVAK], 'книга');

        page.tap('.headword-term ruby');
        page.advance(300);
        page.tap('.headword-term ruby');
        page.tap('.headword-term rt');

        assert.deepEqual(page.native.copied, []);
    });

    it('forgets the tapped character when something else is tapped or shown before its lookup', async () => {
        const page = await openTapPage(EAST_ASIAN_DICTIONARIES, '食べる');

        page.tap('.headword-kanji-link');
        page.tap('.gloss-content');
        page.advance(300);
        page.tap('.headword-kanji-link');
        const isShown = page.lookup('猫');
        while (page.headwords('dictionary-entries')[0] !== '猫') { await new Promise((resolve) => { setImmediate(resolve); }); }
        page.advance(300);
        await isShown;

        assert.deepEqual(page.native.openedQueries, []);
    });

    it('starts the flash again for a second copy, and removes it when it has faded', async () => {
        const page = await openTapPage([RUSSIAN_SLOVAK], 'книга');

        page.doubleTap('.headword-term ruby');
        const first = page.document.querySelector('.copy-flash');
        page.doubleTap('.headword-term ruby');
        const second = page.document.querySelector('.copy-flash');
        const flashCount = page.flashes().length;
        second.dispatchEvent(new page.window.Event('animationend'));

        assert.deepEqual(page.native.copied, ['книга', 'книга']);
        assert.notEqual(second, first);
        assert.equal(flashCount, 1);
        assert.deepEqual(page.flashes(), []);
    });

    it('keeps a double click from selecting the word, and only there', async () => {
        const page = await openTapPage([RUSSIAN_SLOVAK], 'книга');
        const press = (selector, detail) => {
            const event = new page.window.MouseEvent('mousedown', {bubbles: true, cancelable: true, detail});
            page.document.querySelector(selector).dispatchEvent(event);
            return event.defaultPrevented;
        };

        assert.equal(press('.headword-term ruby', 2), true);
        assert.equal(press('.headword-term ruby', 1), false);
        assert.equal(press('.gloss-content', 2), false);
    });
});

describe('Slovak words without their accents', () => {
    /** A Slovak dictionary with the words as headwords, each defined by its own name in capitals. */
    const slovak = (words, fields = {}) => ({...SLOVAK_RUSSIAN, terms: words.map((word) => term(word, [word.toUpperCase()])), ...fields});
    const slovakForms = (...forms) => ({...SK_FORMS, terms: forms.map(([form, lemma]) => formOf(form, lemma, ['form']))});
    const english = (...words) => ({
        title: 'en-ru', revision: '1', sourceLanguage: 'en', targetLanguage: 'ru', terms: words.map((word) => term(word, [`English ${word}`])),
    });
    const definitions = (page) => page.texts('#dictionary-entries .gloss-content');
    const turnGuessesOff = (native) => { native.settings.findsSimilarWords = false; };

    for (const findsSimilarWords of [true, false]) {
        it(`finds the headword of an accented form, and searches definitions for it, when guesses are ${findsSimilarWords ? 'on' : 'off'}`, async () => {
            const russian = {...RUSSIAN_SLOVAK, terms: [term('большой', [senses('veľký')])]};
            const page = openPage([russian, slovak(['veľký']), slovakForms(['veľká', 'veľký'])], (native) => {
                native.settings.findsSimilarWords = findsSimilarWords;
            });

            await page.lookup('velka');

            assert.deepEqual(page.headwords('dictionary-entries'), ['veľký']);
            assert.deepEqual(page.texts('#dictionary-entries .inflection'), ['form']);
            assert.deepEqual(page.headwords('definition-matches'), ['большой']);
            assert.deepEqual(page.texts('#definition-matches mark'), ['veľký']);
            assert.equal(page.document.getElementById('similar-words').hidden, true);
        });
    }

    it('makes no guesses, and one query for all dictionaries', async () => {
        const page = openPage([slovak(['veľký']), slovakForms(['veľká', 'veľký'])]);

        await page.lookup('velka zena');

        assert.equal(page.native.calls.filter((method) => method === 'findAccentedHeadwords').length, 1);
        assert.equal(page.native.calls.includes('findKnownHeadwords'), false);
        assert.equal(page.native.calls.includes('findKnownWords'), false);
    });

    it('shows accented words directly below the word that the text is itself', async () => {
        const page = openPage([slovak(['byť', 'byt'])]);

        await page.lookup('byt');

        assert.deepEqual(page.headwords('dictionary-entries'), ['byt', 'byť']);
    });

    it('keeps both together at the highest priority among their dictionaries', async () => {
        const accented = slovak(['päť'], {title: 'first'});
        const plain = slovak(['pat'], {title: 'last'});
        const page = openPage([accented, english('pat'), plain]);

        await page.lookup('pat');

        assert.deepEqual(definitions(page), ['PAT', 'PÄŤ', 'English pat']);
    });

    it('puts accented words before or after an English word by priority when no Slovak word matches exactly', async () => {
        const page = openPage([slovak(['šťať', 'štát', 'stáť', 'sťať', 'stať']), english('stat')]);

        await page.lookup('stat');
        const slovakFirst = page.headwords('dictionary-entries');
        page.native.dictionaries.reverse();
        page.window.yominyan.refresh();
        await page.lookup('stat');

        assert.deepEqual(slovakFirst, ['stať', 'stáť', 'sťať', 'štát', 'šťať', 'stat']);
        assert.deepEqual(page.headwords('dictionary-entries'), ['stat', 'stať', 'stáť', 'sťať', 'štát', 'šťať']);
    });

    for (const [text, words, expected] of [
        ['velká', ['veľká', 'velka'], ['veľká']],
        ['velká', ['veľka'], []],
        ['súd', ['súd', 'súď'], ['súd']],
        ['Súd', ['súd', 'súď'], ['súd']],
        ['Byt', ['byt', 'byť'], ['byt', 'byť']],
        ['VELKA', ['veľká'], ['veľká']],
        ['zilina', ['Žilina'], ['Žilina']],
        ['vianocny stromcek', ['vianočný stromček'], ['vianočný stromček']],
        ['velka'.normalize('NFD'), ['veľká'], ['veľká']],
        ['(velka)?', ['veľká'], ['veľká']],
    ]) {
        it(`finds ${expected.join(', ') || 'nothing'} for ${text} when the dictionary has ${words.join(', ')}`, async () => {
            const page = openPage([slovak(words)], turnGuessesOff);

            await page.lookup(text);

            assert.deepEqual(page.headwords('dictionary-entries'), expected);
        });
    }

    it('leaves words that differ only in capitals to Yomitan', async () => {
        const page = openPage([slovak(['mat', 'MAT', 'mať'])], turnGuessesOff);

        await page.lookup('mat');

        assert.deepEqual(page.headwords('dictionary-entries'), ['mat', 'mať']);
    });

    it('still shows a word that the text is a form of', async () => {
        const page = openPage([slovak(['sud', 'súd']), slovakForms(['sud', 'súd'], ['súd', 'sud'], ['súď', 'súdiť'])]);

        await page.lookup('súd');
        const withAccent = page.headwords('dictionary-entries');
        await page.lookup('sud');

        assert.deepEqual(withAccent, ['súd', 'sud']);
        assert.deepEqual(page.headwords('dictionary-entries'), ['sud', 'súd']);
    });

    it('applies the rules to each shorter start of the text', async () => {
        const page = openPage([slovak(['byť v pohode', 'byť', 'byt', 'veľká']), english('byt')]);

        await page.lookup('velka zena');
        const oneWord = page.headwords('dictionary-entries');
        await page.lookup('byt v pohode');

        assert.deepEqual(oneWord, ['veľká']);
        assert.deepEqual(definitions(page), ['BYŤ V POHODE', 'BYT', 'BYŤ', 'English byt']);
    });

    it('searches definitions only for the base forms of what the whole text finds', async () => {
        const russian = {...RUSSIAN_SLOVAK, terms: [term('большой', [senses('veľký')])]};
        const page = openPage([russian, slovak(['veľký']), slovakForms(['veľká', 'veľký'])], turnGuessesOff);

        await page.lookup('velka zena');

        assert.deepEqual(page.headwords('dictionary-entries'), ['veľký']);
        assert.deepEqual(page.headwords('definition-matches'), []);
    });

    it('finds words that can be read as pinyin, unless Chinese is chosen', async () => {
        const page = openPage([slovak(['žena']), CHINESE_ENGLISH]);

        await page.lookup('zena');
        const automatic = page.headwords('dictionary-entries');
        const queries = page.native.calls.filter((method) => method === 'findAccentedHeadwords').length;
        await page.lookup('zena', 'fromChinese');

        assert.deepEqual(automatic, ['žena']);
        assert.deepEqual(page.headwords('dictionary-entries'), []);
        assert.equal(page.native.calls.filter((method) => method === 'findAccentedHeadwords').length, queries);
    });
});

describe('misread words', () => {
    for (const [text, word, headword] of [
        ['кннгами', 'книгами', 'книга'],
        ['кнuга', 'книга', 'книга'],
        ['ккнига', 'книга', 'книга'],
        ['книгак', 'книга', 'книга'],
        ['книа', 'книга', 'книга'],
        ['мол0ко', 'молоко', 'молоко'],
        ['мoлoкo', 'молоко', 'молоко'],
        ['моло- ко', 'молоко', 'молоко'],
        ['кннга упала', 'книга', 'книга'],
    ]) {
        it(`finds ${headword} when the text is ${text}`, async () => {
            const page = openPage();

            await page.lookup(text);

            assert.deepEqual(page.headwords('dictionary-entries'), [headword]);
            assert.equal(page.document.getElementById('similar-words').hidden, false);
            assert.equal(page.texts('#similar-word-list a')[0], word);
        });
    }

    it('ignores a hyphenation mark inside a word', async () => {
        const page = openPage();

        await page.lookup('моло\u00ADко');

        assert.deepEqual(page.headwords('dictionary-entries'), ['молоко']);
        assert.equal(page.document.getElementById('similar-words').hidden, true);
    });

    it('guesses the accents of Slovak words when the dictionary was imported before the app stored keys without them', async () => {
        const page = openPage([{...SLOVAK_RUSSIAN, hasUnaccentedKeys: false, terms: [term('čítať', [senses('читать')])]}, RUSSIAN_SLOVAK]);

        await page.lookup('citat');

        assert.deepEqual(page.headwords('dictionary-entries'), ['čítať']);
        assert.deepEqual(page.texts('#similar-word-list a'), ['čítať']);
    });

    it('searches definitions for the similar word, and marks it there', async () => {
        const page = openPage([WIKTIONARY_RU_EN]);

        await page.lookup('b0ok');

        assert.deepEqual(page.headwords('definition-matches'), ['книга']);
        assert.deepEqual(page.texts('#definition-matches mark'), ['book']);
        assert.deepEqual(page.texts('#similar-word-list a'), ['book']);
    });

    it('prefers the likelier word when headwords and definitions have different ones', async () => {
        const page = openPage([{...SLOVAK_RUSSIAN, terms: [term('bok', [senses('бок')])]}, WIKTIONARY_RU_EN]);

        await page.lookup('b0ok');

        assert.deepEqual(page.headwords('dictionary-entries'), []);
        assert.deepEqual(page.headwords('definition-matches'), ['книга']);
        assert.deepEqual(page.texts('#similar-word-list a'), ['book']);
    });

    it('finds a Japanese word whose kana were read as Chinese characters', async () => {
        const page = openPage([{...JAPANESE_ENGLISH, terms: [term('カメラ', ['camera']), term('力', ['power'])]}]);

        await page.lookup('力メラ');

        assert.deepEqual(page.headwords('dictionary-entries'), ['カメラ', '力']);
    });

    it('finds a misread Japanese word in kana whose headword is written in kanji', async () => {
        const page = openPage([{...JAPANESE_ENGLISH, terms: [term('切手', ['stamp'], {reading: 'きって'})]}]);

        await page.lookup('きつて');

        assert.deepEqual(page.headwords('dictionary-entries'), ['切手']);
        assert.deepEqual(page.texts('#similar-word-list a'), ['きって']);
    });

    it('leaves a text alone that matches exactly', async () => {
        const page = openPage();

        await page.lookup('книга');

        assert.equal(page.document.getElementById('similar-words').hidden, true);
        assert.equal(page.native.calls.includes('findKnownHeadwords'), false);
    });

    it('shows nothing for a word that resembles no other', async () => {
        const page = openPage();

        await page.lookup('щщщщщщ');

        assert.equal(page.document.getElementById('no-results').hidden, false);
        assert.equal(page.document.getElementById('similar-words').hidden, true);
    });

    it('finds only exact matches when the setting is off', async () => {
        const page = openPage(ALL_DICTIONARIES, (native) => { native.settings.findsSimilarWords = false; });

        await page.lookup('кннга');

        assert.deepEqual(page.headwords('dictionary-entries'), []);
        assert.equal(page.document.getElementById('no-results').hidden, false);
    });

    it('looks up the similar word itself when it is tapped', async () => {
        const page = openPage();
        await page.lookup('кннга');

        page.document.querySelector('#similar-word-list a').click();

        assert.deepEqual(page.native.openedQueries, ['книга']);
    });
});

describe('audio', () => {
    const RECORDING = {status: 200, contentType: 'audio/mpeg', body: 'AAEC'};

    /** What the dictionary of ChineseClass101 returns, as far as Yomitan reads it. */
    const createDictionaryPage = (word) => ({
        status: 200,
        contentType: 'text/html; charset=UTF-8',
        body: Buffer.from(`<div class="dc-result-row"><audio><source src="/audio/1.mp3"></audio><span class="dc-vocab">${word}</span></div>`).toString('base64'),
    });

    it('plays the recording Yomitan finds, and downloads it once', async () => {
        const page = openPage([CHINESE_ENGLISH], (native) => {
            native.respond = ({url, method}) => {
                if (method === 'POST') { return {url, ...createDictionaryPage('大学')}; }
                return url.endsWith('.mp3') ? {url, ...RECORDING} : null;
            };
        });
        await page.lookup('大学');

        await page.playAudio();
        const requestCount = page.native.requests.length;
        await page.playAudio();

        assert.deepEqual(page.played, ['data:audio/mpeg;base64,AAEC', 'data:audio/mpeg;base64,AAEC']);
        assert.deepEqual(page.native.spoken, []);
        assert.equal(page.native.requests.length, requestCount);
        const form = page.native.requests.find(({method}) => method === 'POST');
        assert.equal(form.url, 'https://www.chineseclass101.com/learningcenter/reference/dictionary_post');
        assert.equal(form.contentType, 'application/x-www-form-urlencoded');
        assert.equal(new URLSearchParams(form.body).get('search_query'), '大学');
        assert.equal(page.native.requests.at(-1).url, 'https://www.chineseclass101.com/audio/1.mp3');
    });

    it('plays the recording of the entry\'s reading when a character has several', async () => {
        const createRow = (file, pinyin) => `<div class="dc-result-row"><audio><source src="/audio/${file}.mp3"></audio>
            <span class="dc-vocab">行</span><span class="dc-vocab_romanization">${pinyin}</span></div>`;
        const body = Buffer.from(createRow('xing', 'xíng') + createRow('hang', 'háng')).toString('base64');
        const readings = ['háng', 'xíng', 'héng'];
        const page = openPage([{...CHINESE_ENGLISH, terms: readings.map((reading) => term('行', [reading], {reading}))}], (native) => {
            native.respond = ({url, method}) => {
                if (method === 'POST') { return {url, status: 200, contentType: 'text/html; charset=UTF-8', body}; }
                return url.endsWith('.mp3') ? {url, ...RECORDING} : null;
            };
        });
        await page.lookup('行');

        const shown = page.texts('.entry .headword-term rt');
        for (const i of readings.keys()) { await page.playAudio(i); }

        const files = page.native.requests.map(({url}) => url).filter((url) => url.endsWith('.mp3'));
        assert.deepEqual(files.map((url) => url.match(/(\w+)\.mp3/)[1]), shown.filter((reading) => reading !== 'héng')
            .map((reading) => (reading === 'háng' ? 'hang' : 'xing')));
        assert.deepEqual(page.native.spoken, ['行']);
    });

    it('asks Lingua Libre for Mandarin recordings of a Chinese word', async () => {
        const page = openPage([CHINESE_ENGLISH]);
        await page.lookup('大学');

        await page.playAudio();

        assert.ok(page.native.requests.some(({url}) => url.includes('Lingua_Libre_pronunciation-cmn')));
    });

    it('lets the phone read the word when there is no recording', async () => {
        const page = openPage([CHINESE_ENGLISH]);
        await page.lookup('大学');

        await page.playAudio();

        assert.deepEqual(page.played, []);
        assert.deepEqual(page.native.spoken, ['大学']);
    });

    it('lets the phone read the kana of a Japanese word', async () => {
        const page = openPage([JAPANESE_ENGLISH]);
        await page.lookup('猫');

        await page.playAudio();

        assert.deepEqual(page.native.spoken, ['ねこ']);
    });

    it('looks for no recording of a Slovak word, because Yomitan does not know the language', async () => {
        const page = openPage([SLOVAK_RUSSIAN]);
        await page.lookup('kniha');

        await page.playAudio();

        assert.deepEqual(page.native.requests, []);
        assert.deepEqual(page.native.spoken, ['kniha']);
    });

    it('says so when there is neither a recording nor a voice', async () => {
        const page = openPage([CHINESE_ENGLISH], (native) => { native.voices = []; });
        await page.lookup('大学');

        await page.playAudio();

        assert.match(page.document.getElementById('content-footer').textContent, /no voice/);
    });

    it('plays only the last word when another one is tapped before the first is found', async () => {
        const page = openPage([CHINESE_ENGLISH]);
        await page.lookup('大学');

        await Promise.all([page.playAudio(0), page.lookup('学').then(() => page.playAudio(0))]);

        assert.deepEqual(page.native.spoken, ['学']);
    });
});

describe('direction', () => {
    it('ignores the script of the text when a direction is chosen', async () => {
        const page = openPage();

        await page.lookup('книга', 'toRussian');
        const toRussian = page.headwords('dictionary-entries');
        await page.lookup('книга', 'fromRussian');

        assert.deepEqual(toRussian, []);
        assert.deepEqual(page.headwords('dictionary-entries'), ['книга']);
    });
});

describe('page', () => {
    it('says so when nothing is found', async () => {
        const page = openPage();

        await page.lookup('ъъъ');

        assert.equal(page.document.getElementById('no-results').hidden, false);
        assert.equal(page.document.getElementById('no-dictionaries').hidden, true);
    });

    it('offers to import a dictionary when none covers the direction', async () => {
        const page = openPage([SLOVAK_RUSSIAN]);

        await page.lookup('книга');
        page.document.getElementById('open-dictionaries').click();

        assert.equal(page.document.getElementById('no-dictionaries').hidden, false);
        assert.equal(page.document.getElementById('no-results').hidden, true);
        assert.equal(page.native.openedDictionaries, 1);
    });

    it('shows only the latest lookup when several overlap', async () => {
        const page = openPage();

        await Promise.all([page.lookup('книга'), page.lookup('молоко'), page.lookup('ёлка')]);

        assert.deepEqual(page.headwords('dictionary-entries'), ['ёлка']);
    });

    it('looks nothing up for texts that a newer one replaced before their turn', async () => {
        const page = openPage();
        await page.lookup('ёлка');
        const callsForOne = page.native.calls.length;
        await page.lookup('ёлка');
        const callsWhenWarm = page.native.calls.length - callsForOne;

        await Promise.all([page.lookup('м'), page.lookup('мо'), page.lookup('мол'), page.lookup('ёлка')]);

        assert.equal(page.native.calls.length, callsForOne + 2 * callsWhenWarm);
        assert.deepEqual(page.headwords('dictionary-entries'), ['ёлка']);
    });

    it('warms up without showing or reporting anything, and not once a lookup has run', async () => {
        const page = openPage();

        await page.window.yominyan.warmUp();
        const callsOfWarmUp = page.native.calls.length;
        const reports = page.native.resultReports;
        const entryCount = page.document.querySelectorAll('.entry').length;
        await page.lookup('ёлка');
        const callsBefore = page.native.calls.length;
        await page.window.yominyan.warmUp();

        assert.ok(callsOfWarmUp > 0);
        assert.deepEqual([reports, entryCount], [0, 0]);
        assert.equal(page.native.calls.length, callsBefore);
        assert.deepEqual(page.headwords('dictionary-entries'), ['ёлка']);
        assert.deepEqual(page.native.errors, []);
    });

    it('applies custom CSS after the styles of dictionaries, which stay limited to their own entries', async () => {
        const page = openPage(ALL_DICTIONARIES, (native) => { native.customCss = '.gloss-content { font-size: 1.2em }'; });

        await page.lookup('книга');

        const styles = page.texts('head style');
        assert.match(styles.at(-2), /^\[data-dictionary="Dictionary ru-sk"\] \{ol\[data-sc-content/);
        assert.equal(styles.at(-1), '.gloss-content { font-size: 1.2em }');
    });

    it('takes over new settings and dictionaries on refresh', async () => {
        const page = openPage([RUSSIAN_SLOVAK]);
        await page.lookup('книга');

        page.native.dictionaries = [WIKTIONARY_RU_EN];
        page.native.settings = {theme: 'dark', backgroundColor: '#101010', primaryColor: '#ffb0ca'};
        page.window.yominyan.refresh();
        await page.lookup('книга');

        assert.deepEqual(page.texts('.definition-tag-list .tag[data-category=dictionary]'), ['wty-ru-en']);
        assert.equal(page.document.documentElement.dataset.theme, 'dark');
        assert.equal(page.document.documentElement.style.getPropertyValue('--background-color'), '#101010');
        assert.equal(page.document.documentElement.style.getPropertyValue('--primary-color'), '#ffb0ca');
    });

    it('looks up the target when a link inside an entry is tapped', async () => {
        const link = {type: 'structured-content', content: {tag: 'a', href: '?query=книга&wildcards=off', content: 'see книга'}};
        const page = openPage([{...RUSSIAN_SLOVAK, terms: [term('книжка', [link])]}]);
        await page.lookup('книжка');

        page.document.querySelector('.gloss-link').click();

        assert.deepEqual(page.native.openedQueries, ['книга']);
    });

    it('keeps only web addresses as links to outside', async () => {
        const createLink = (href) => ({type: 'structured-content', content: {tag: 'a', href, content: href}});
        const hrefs = ['https://example.org/kniha', 'javascript:alert(1)', ' java\nscript:alert(1)', 'intent://scan/#Intent;end'];
        const page = openPage([{...RUSSIAN_SLOVAK, terms: [term('книжка', hrefs.map(createLink))]}]);

        await page.lookup('книжка');

        const links = [...page.document.querySelectorAll('.gloss-link')];
        assert.deepEqual(links.map((link) => link.getAttribute('href')), ['https://example.org/kniha', null, null, null]);
    });

    it('shows a placeholder when an entry contains an image', async () => {
        const page = openPage([{...RUSSIAN_SLOVAK, terms: [term('кот', [{type: 'image', path: 'cat.png', width: 10, height: 10}, 'kocúr'])]}]);

        await page.lookup('кот');

        assert.equal(page.document.querySelectorAll('.gloss-image-container').length, 1);
        assert.deepEqual(page.texts('.gloss-content').at(-1), 'kocúr');
    });

    it('explains a tag when it is tapped', async () => {
        const page = openPage();
        await page.lookup('книга');

        page.document.querySelector('.definition-tag-list .tag-label').click();

        assert.match(page.document.getElementById('content-footer').textContent, /ženský rod/);
    });

    it('resolves a form whose dictionary has no entry for the lemma', async () => {
        const forms = {...SK_FORMS, title: 'ru forms', sourceLanguage: 'ru', targetLanguage: 'ru', terms: [formOf('молоком', 'молоко', ['ins', 'sg'])]};
        const page = openPage([RUSSIAN_SLOVAK, forms]);

        await page.lookup('молоком');

        assert.deepEqual(page.headwords('dictionary-entries'), ['молоко']);
        assert.deepEqual(page.texts('.inflection'), ['ins', 'sg']);
    });
});
