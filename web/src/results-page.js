import {addScopeToCss, addScopeToCssLegacy} from 'yomitan/js/core/utilities.js';
import {DisplayGenerator} from 'yomitan/js/display/display-generator.js';
import {DisplayNotification} from 'yomitan/js/display/display-notification.js';
import {WordAudio} from './audio.js';
import {ContentManager} from './content-manager.js';
import {arrangeInflectionRows, fitHeadwords} from './entry-layout.js';
import {HeadwordTaps} from './headword-taps.js';
import {highlight} from './highlight.js';

/** Before Chromium 120, CSS nesting skips rules whose selector starts with an element name. */
const NESTING_CHROMIUM_VERSION = 120;

/** How many entries are laid out at a time; the first ones fill the screen. */
const ENTRIES_AT_ONCE = 4;

/** Shows lookup results as Yomitan's popup does. */
export class ResultsPage {
    /** @param {import('./bridge.js').Bridge} bridge */
    constructor(bridge) {
        this._bridge = bridge;
        this._generator = new DisplayGenerator(new ContentManager((query) => bridge.openQuery(query)), null);
        this._audio = new WordAudio(bridge);
        this._headwordTaps = new HeadwordTaps((text) => bridge.copy(text), (character) => bridge.openQuery(character));
        this._notification = null;
        this._dictionaryInfo = [];
        this._inflectionRows = false;
        /** changes with every `show`, so an unfinished older one stops */
        this._token = null;

        getElement('open-dictionaries').addEventListener('click', (event) => {
            event.preventDefault();
            bridge.openDictionaries();
        });
        // laying out measures an entry, so entries wait until they are at most one screen away
        this._nearScreen = new IntersectionObserver((records) => {
            const entries = records.filter(({isIntersecting}) => isIntersecting).map(({target}) => target);
            for (const entry of entries) { this._nearScreen.unobserve(entry); }
            this._layOut(entries);
        }, {rootMargin: '100% 0px'});
        // results looked up before the page is on the screen are laid out once it has a width
        let pageWidth = document.documentElement.clientWidth;
        window.addEventListener('resize', () => {
            const newWidth = document.documentElement.clientWidth;
            // the keyboard only changes the height, which no layout depends on
            if (newWidth === pageWidth) { return; }
            pageWidth = newWidth;

            this._nearScreen.disconnect();
            for (const entry of document.querySelectorAll('.entry')) { this._nearScreen.observe(entry); }
        });
    }

    async prepare() {
        await this._generator.prepare();
        this._notification = new DisplayNotification(
            getElement('content-footer'),
            this._generator.instantiateTemplate('footer-notification'),
        );
        this.refresh();
    }

    /** Applies the settings, the dictionaries' styles and the custom CSS again. */
    refresh() {
        this._dictionaryInfo = this._bridge.getDictionaryInfo();
        getElement('dictionary-styles').textContent = this._dictionaryInfo.map(scopeStyles).join('\n');
        getElement('custom-css').textContent = this._bridge.getCustomCss();
        this.refreshAppearance();
    }

    /** Applies the theme and colors of the screen around the page, and the font size. */
    refreshAppearance() {
        const {theme, backgroundColor, primaryColor, fontSize, inflectionRows} = this._bridge.getSettings();
        this._inflectionRows = inflectionRows;
        const {dataset, style} = document.documentElement;
        dataset.theme = theme;
        style.setProperty('--background-color', backgroundColor);
        style.setProperty('--primary-color', primaryColor);
        // Yomitan's styles scale everything else with it
        style.fontSize = `${fontSize}px`;
    }

    /** @param {import('./lookup.js').LookupResults} results */
    async show({headwords, characters, definitionMatches, similarWords, searchedForms, hasDictionaries}) {
        const token = {};
        this._token = token;
        this._clear();

        const isEmpty = headwords.length + characters.length + definitionMatches.length === 0;
        getElement('no-results').hidden = !(isEmpty && hasDictionaries);
        getElement('no-dictionaries').hidden = hasDictionaries;
        getElement('found-in-definitions').hidden = definitionMatches.length === 0;

        this._showSimilarWords(isEmpty ? [] : similarWords);

        const entries = [
            ...[...headwords, ...characters].map((result) => ({...result, container: getElement('dictionary-entries'), forms: null})),
            ...definitionMatches.map((result) => ({...result, container: getElement('definition-matches'), forms: searchedForms})),
        ];
        for (let i = 0; i < entries.length; i += ENTRIES_AT_ONCE) {
            const nodes = entries.slice(i, i + ENTRIES_AT_ONCE).map(({entry, language, container, forms}) => {
                const node = this._createEntry(entry, language);
                if (forms !== null) { highlightDefinitions(node, forms); }
                container.append(node);
                return node;
            });

            if (i === 0) {
                this._layOut(nodes);
                this._bridge.onResults();
            } else {
                for (const node of nodes) { this._nearScreen.observe(node); }
            }
            // the rest may take a moment without blocking the first ones
            await nextTask();
            if (this._token !== token) { return; }
        }
        this._bridge.onResults();
    }

    /** Creates and lays out the first entries as `show` does, where nobody sees them. */
    rehearse({headwords, definitionMatches}) {
        const box = document.createElement('div');
        box.style.cssText = 'position: absolute; visibility: hidden;';
        document.body.append(box);

        const nodes = [...headwords, ...definitionMatches].slice(0, ENTRIES_AT_ONCE).map(({entry, language}) => this._createEntry(entry, language));
        box.append(...nodes);
        this._layOut(nodes);
        box.remove();
    }

    /** Says that the results are for other words than the text, each a link to look it up itself. */
    _showSimilarWords(words) {
        getElement('similar-words').hidden = words.length === 0;
        getElement('similar-word-list').replaceChildren(...words.map((word) => {
            const link = document.createElement('a');
            link.href = '#';
            link.textContent = word;
            link.addEventListener('click', (event) => {
                event.preventDefault();
                this._bridge.openQuery(word);
            });
            return link;
        }));
    }

    _clear() {
        this._notification.close();
        this._headwordTaps.cancel();
        this._nearScreen.disconnect();
        for (const id of ['dictionary-entries', 'definition-matches']) { getElement(id).replaceChildren(); }
        window.scrollTo(0, 0);
    }

    _createEntry(entry, language) {
        this._generator.updateLanguage(language);
        const node = entry.type === 'kanji' ?
            this._generator.createKanjiEntry(entry, this._dictionaryInfo) :
            this._generator.createTermEntry(entry, this._dictionaryInfo);

        for (const label of node.querySelectorAll('.tag-label')) {
            label.addEventListener('click', () => {
                this._notify(this._generator.createTagFooterNotificationDetails(label.parentElement, entry));
            });
        }
        for (const inflection of node.querySelectorAll('.inflection[title]')) {
            inflection.addEventListener('click', () => { this._notify(inflection.title); });
        }
        // entries of single characters have no such button
        const playButton = node.querySelector('.actions [data-action=play-audio]');
        playButton?.addEventListener('click', () => { void this._playAudio(playButton, entry.headwords[0], language); });
        return node;
    }

    async _playAudio(button, headword, language) {
        button.disabled = true;
        const isPlayed = await this._audio.play(headword, language);
        button.disabled = false;
        if (!isPlayed) { this._notify('Found no recording, and this phone has no voice for the language'); }
    }

    _layOut(entries) {
        fitHeadwords(entries);
        if (this._inflectionRows) { arrangeInflectionRows(entries); }
    }

    _notify(content) {
        this._notification.setContent(content);
        this._notification.open();
    }
}

/** Marks the searched forms in the entry's definitions and unfolds a section that hides them all. */
function highlightDefinitions(entry, forms) {
    for (const definition of entry.querySelectorAll('.gloss-list')) { highlight(definition, forms); }

    const marks = [...entry.querySelectorAll('mark')];
    if (marks.length === 0 || marks.some((mark) => mark.closest('details:not([open])') === null)) { return; }
    marks[0].closest('details').open = true;
}

/** Limits a dictionary's styles to its own definitions, as Yomitan does. */
function scopeStyles({title, styles}) {
    if (!styles) { return ''; }

    const scope = `[data-dictionary="${CSS.escape(title)}"]`;
    const chromiumVersion = Number(navigator.userAgent.match(/Chrome\/(\d+)/)?.[1] ?? NESTING_CHROMIUM_VERSION);
    return chromiumVersion >= NESTING_CHROMIUM_VERSION ? addScopeToCss(styles, scope) : addScopeToCssLegacy(styles, scope);
}

/** @returns {HTMLElement} */
function getElement(id) {
    return document.getElementById(id);
}

function nextTask() {
    return new Promise((resolve) => { setTimeout(resolve, 0); });
}
