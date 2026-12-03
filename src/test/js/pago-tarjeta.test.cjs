const {test} = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const {readFileSync} = require('node:fs');
const source = readFileSync('src/main/resources/static/js/pago-tarjeta.js', 'utf8');

function setup() {
    function element() {
        const classes = new Set();
        return {value: '', dataset: {}, events: {}, style: {}, maxLength: 3, type: 'password',
            classList: {contains: c => classes.has(c), add: c => classes.add(c), remove: c => classes.delete(c),
                toggle(c, force) { const on = force ?? !classes.has(c); on ? classes.add(c) : classes.delete(c); return on; }},
            addEventListener(e, fn) { (this.events[e] ??= []).push(fn); },
            dispatch(e) { (this.events[e] || []).forEach(fn => fn()); },
            setAttribute(k, v) { this[k] = v; }};
    }
    const fields = Object.fromEntries(['numero', 'nombre', 'vence', 'cvv'].map(k => [k, element()]));
    const views = {};
    const card = element();
    card.querySelectorAll = s => [views[s] ??= element()];
    const ids = {tarjetaVista: card, tarjetaMarca: element()};
    vm.runInNewContext(source, {document: {
        getElementById: id => ids[id],
        querySelector: s => fields[s.match(/"(.*?)"/)[1]]
    }, matchMedia: () => ({matches: false}), Math: {random: () => { throw new Error('No se permite seleccionar al azar'); }, floor: Math.floor}});
    return {card, fields, ids, enter(n) { fields.numero.value = n; fields.numero.dispatch('input'); }};
}

test('prefijos y límites de las tres marcas, sin aceptar rangos vecinos', () => {
    const s = setup();
    for (const [number, brand] of [['4','visa'], ['34','amex'], ['37','amex'], ['51','mastercard'],
        ['55','mastercard'], ['2221','mastercard'], ['2720','mastercard'], ['2220',''],
        ['2721',''], ['50',''], ['56',''], ['35',''], ['222',''], ['','']]) {
        s.enter(number);
        assert.equal(s.card.dataset.marca, brand, number);
    }
});
test('diseños fijos al completar, borrar y cambiar de marca', () => {
    const s = setup();
    for (let vuelta = 0; vuelta < 3; vuelta++) {
        for (const [prefix, full, design] of [
            ['4', '4111111111111111', 'agua'],
            ['55', '5555555555554444', 'oceano'],
            ['37', '378282246310005', 'platino']]) {
            s.enter(prefix);
            assert.equal(s.card.dataset.diseno, design);
            s.enter(full);
            assert.equal(s.card.dataset.diseno, design);
            assert.equal(s.card.dataset.pieza, '');
            s.enter('');
            assert.equal(s.card.dataset.diseno, '');
        }
    }
});
test('números de prueba con diseño vertical y regreso al diseño de la marca', () => {
    const s = setup();
    s.enter('4242424242424242');
    assert.equal(s.card.dataset.diseno, 'vertical');
    s.enter('424242424242424');
    assert.equal(s.card.dataset.diseno, 'agua');
    s.enter('371449635398431');
    assert.equal(s.card.dataset.diseno, 'vertical-dorso');
    assert.equal(s.card.dataset.pieza, '');
    s.enter('37144963539843');
    assert.equal(s.card.dataset.diseno, 'platino');
    assert.equal(s.card.dataset.pieza, '');
});
test('formato Amex, longitud Visa y código de seguridad por marca', () => {
    const s = setup();
    s.enter('378282246310005');
    assert.equal(s.fields.numero.value, '3782 822463 10005');
    assert.equal(s.fields.cvv.maxLength, 4);
    s.enter('4000000000000000000');
    assert.equal(s.fields.numero.value.replace(/ /g, '').length, 19);
    assert.equal(s.card.dataset.numeroLargo, 'true');
    assert.equal(s.fields.cvv.maxLength, 3);
    s.enter('');
    assert.equal(s.card.dataset.diseno, '');
});
test('el clic en la tarjeta alterna frente y reverso', () => {
    const s = setup();
    s.card.dispatch('click');
    assert.ok(s.card.classList.contains('rv-tarjeta-volteada'));
    s.card.dispatch('click');
    assert.equal(s.card.classList.contains('rv-tarjeta-volteada'), false);
});
