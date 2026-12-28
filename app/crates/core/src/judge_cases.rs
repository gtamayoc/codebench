//! Entradas de los casos juez: pequeñas, de borde y de tamaño máximo, dentro de los límites de cada parámetro.
//!
//! La misma semilla, firma y límites dan siempre las mismas entradas.

use std::collections::HashSet;

use crate::generator::Random;
use crate::json::{self, Value};
use crate::limits::{Limits, Range, expand};
use crate::problem::ParamKind;

pub const DEFAULT_COUNT: usize = 145;
pub const MIN_COUNT: usize = 20;
pub const MAX_COUNT: usize = 500;
/// Tamaño de un caso pequeño: se lee de un vistazo.
const SMALL: i64 = 12;
/// Tamaño de un caso de borde.
const MEDIUM: i64 = 50;
/// Intentos de sacar una entrada que no haya salido ya.
const ATTEMPTS: usize = 40;
/// Texto que pueden sumar los casos grandes.
const LARGE_BUDGET: usize = 40 * 1024 * 1024;
/// El rango de un campo que el tipo no tiene.
const NONE: Range = Range { min: 0, max: 0 };

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum Group {
    Small,
    Edge,
    Large,
}

#[derive(Clone, Debug, PartialEq)]
pub struct Input {
    pub group: Group,
    /// Elementos y caracteres que suma: los casos se ordenan por esto.
    pub weight: usize,
    pub text: String,
}

/// Formas de un caso de borde. Se recorren en orden, así todas salen.
#[derive(Clone, Copy, PartialEq)]
enum Edge {
    Shortest,
    Smallest,
    Largest,
    Equal,
    Sorted,
    Reversed,
    Mixed,
    Extremes,
    Longest,
}

const EDGES: [Edge; 9] = [
    Edge::Shortest,
    Edge::Smallest,
    Edge::Largest,
    Edge::Equal,
    Edge::Sorted,
    Edge::Reversed,
    Edge::Mixed,
    Edge::Extremes,
    Edge::Longest,
];

const LARGE_SHAPES: [Edge; 4] = [Edge::Sorted, Edge::Equal, Edge::Reversed, Edge::Extremes];

pub struct Inputs<'a> {
    limits: &'a [Limits],
    alphabets: Vec<Vec<char>>,
    rng: Random,
    seen: HashSet<u64>,
    edge: usize,
    large: usize,
    large_bytes: usize,
    /// La referencia rechazó entradas: los enteros sueltos se sacan casi siempre de los arreglos.
    pub related: bool,
    /// Los casos grandes no cabían todos y algunos se hicieron pequeños.
    pub reduced: bool,
}

/// FNV-1a de 64 bits. El algoritmo de `DefaultHasher` puede cambiar con la versión de Rust, y de él depende qué
/// entradas se dan por repetidas.
fn fnv1a(text: &str) -> u64 {
    text.bytes().fold(0xcbf2_9ce4_8422_2325, |hash, byte| {
        (hash ^ u64::from(byte)).wrapping_mul(0x0000_0100_0000_01b3)
    })
}

/// Cuántos de cada grupo: un 60 % pequeños, un 30 % de borde y un 10 % grandes.
pub fn shares(count: usize) -> [(Group, usize); 3] {
    let large = count / 10;
    let edge = count * 3 / 10;
    [
        (Group::Small, count - edge - large),
        (Group::Edge, edge),
        (Group::Large, large),
    ]
}

impl<'a> Inputs<'a> {
    pub fn new(limits: &'a [Limits], seed: i64) -> Self {
        let alphabet = |l: &Limits| l.alphabet.as_deref().map(expand).unwrap_or_default();
        Self {
            limits,
            alphabets: limits.iter().map(alphabet).collect(),
            rng: Random::new(seed),
            seen: HashSet::new(),
            edge: 0,
            large: 0,
            large_bytes: 0,
            related: false,
            reduced: false,
        }
    }

    /// Hasta `count` entradas nuevas del grupo; menos si ya no quedan distintas.
    pub fn take(&mut self, group: Group, count: usize) -> Vec<Input> {
        let mut out = Vec::with_capacity(count);
        for _ in 0..count {
            let fits = group != Group::Large || self.large_bytes < LARGE_BUDGET;
            self.reduced |= !fits;
            let wanted = if fits { group } else { Group::Edge };
            let Some(input) = self.fresh(wanted) else {
                // Un dominio pequeño se agota antes en un grupo que en otro.
                match self.fresh(Group::Small) {
                    Some(input) => out.push(input),
                    None => break,
                }
                continue;
            };
            if group == Group::Large {
                self.large_bytes += input.text.len();
            }
            out.push(input);
        }
        out
    }

    fn fresh(&mut self, group: Group) -> Option<Input> {
        (0..ATTEMPTS).find_map(|_| {
            let input = self.build(group);
            self.seen.insert(fnv1a(&input.text)).then_some(input)
        })
    }

    fn build(&mut self, group: Group) -> Input {
        let edge = match group {
            Group::Small => None,
            Group::Edge => {
                self.edge += 1;
                Some(EDGES[(self.edge - 1) % EDGES.len()])
            }
            // Uno de cada dos grandes tiene una forma que castiga a algún algoritmo.
            Group::Large => {
                self.large += 1;
                let shape = LARGE_SHAPES[(self.large / 2) % LARGE_SHAPES.len()];
                self.large.is_multiple_of(2).then_some(shape)
            }
        };
        // Los arreglos de un problema suelen medir lo mismo o depender unos de otros.
        let shared = self.rng.next_double();
        let same_size = self.rng.next_boolean();
        let mut values: Vec<Value> = Vec::new();
        let mut weight = 0;
        let limits = self.limits;
        for (i, limit) in limits.iter().enumerate() {
            let value: Value = match limit.kind {
                ParamKind::Int => self.scalar(i, group, edge, &values).into(),
                ParamKind::Boolean => self.rng.next_boolean().into(),
                ParamKind::String => {
                    let earlier = self.earlier(i, &values).and_then(Value::as_str);
                    let related = earlier.filter(|_| shared < 0.5).map(str::to_owned);
                    let text = match related {
                        Some(text) => self.variation(i, &text),
                        None => {
                            let range = limit.length.unwrap_or(NONE);
                            let size = self.size(range, group, edge, shared, same_size);
                            self.text(i, size, edge)
                        }
                    };
                    weight += text.chars().count();
                    text.into()
                }
                ParamKind::IntArray | ParamKind::ListNode => {
                    let size = self.elements(limit, group, edge, shared, same_size);
                    weight += size;
                    self.integers(i, size, group, edge).into()
                }
                ParamKind::TreeNode => {
                    let size = self.elements(limit, group, edge, shared, same_size);
                    weight += size;
                    let nodes = self.integers(i, size, group, edge);
                    // Una rama de cien mil nodos desbordaría la pila de cualquier solución recursiva.
                    self.tree(&nodes, edge.filter(|_| group != Group::Large))
                        .into()
                }
                ParamKind::BooleanArray => {
                    let size = self.elements(limit, group, edge, shared, same_size);
                    weight += size;
                    self.booleans(size, edge).into()
                }
                ParamKind::StringArray => {
                    let size = self.elements(limit, group, edge, shared, same_size);
                    let words = self.words(i, size, group, edge);
                    weight += size + words.iter().map(String::len).sum::<usize>();
                    let words: Vec<Value> = words.into_iter().map(Value::from).collect();
                    words.into()
                }
            };
            values.push(value);
        }
        let fields = self.limits.iter().zip(&values);
        let text: Vec<String> = fields
            .map(|(limit, value)| format!("{} = {}", limit.name, json::write_line(value)))
            .collect();
        Input {
            group,
            weight,
            text: text.join(", "),
        }
    }

    fn within(&mut self, range: Range) -> i64 {
        let span = (range.max - range.min + 1) as f64;
        (range.min + (self.rng.next_double() * span) as i64).min(range.max)
    }

    /// Cuántos elementos o nodos.
    fn elements(
        &mut self,
        limit: &Limits,
        group: Group,
        edge: Option<Edge>,
        shared: f64,
        same: bool,
    ) -> usize {
        self.size(limit.size.unwrap_or(NONE), group, edge, shared, same)
    }

    fn size(
        &mut self,
        range: Range,
        group: Group,
        edge: Option<Edge>,
        shared: f64,
        same: bool,
    ) -> usize {
        let top = match (group, edge) {
            (Group::Large, _) => return range.max as usize,
            (_, Some(Edge::Shortest)) => return range.min as usize,
            (_, Some(Edge::Longest)) => {
                return range.max.min(range.min.max(MEDIUM)) as usize;
            }
            (Group::Edge, _) => MEDIUM,
            _ => SMALL,
        };
        let top = range.max.min(top.max(range.min.saturating_add(2)));
        if same {
            // El mismo sorteo para todos los parámetros con los mismos límites.
            let span = (top - range.min + 1) as f64;
            return ((range.min + (shared * span) as i64).min(top)) as usize;
        }
        self.within(Range::new(range.min, top)) as usize
    }

    /// Los valores de un caso: en uno pequeño, cercanos entre sí para que haya repetidos y coincidencias.
    fn window(&mut self, range: Range, group: Group, edge: Option<Edge>, needed: usize) -> Range {
        let near = 0.clamp(range.min, range.max);
        let around = |spread: i64| {
            Range::new(
                (near - spread).max(range.min),
                (near + spread).min(range.max),
            )
        };
        let window = match edge {
            Some(Edge::Smallest) => Range::new(range.min, range.max.min(range.min + 9)),
            Some(Edge::Largest) => Range::new(range.min.max(range.max - 9), range.max),
            Some(_) => range,
            None if group == Group::Large => range,
            None if self.rng.next_double() < if self.related { 0.3 } else { 0.7 } => around(10),
            None => range,
        };
        // Sin repetidos hacen falta tantos valores como elementos.
        if window.max - window.min + 1 < needed as i64 {
            range
        } else {
            window
        }
    }

    fn scalar(&mut self, i: usize, group: Group, edge: Option<Edge>, values: &[Value]) -> i64 {
        let range = self.limits[i].value.unwrap_or(NONE);
        let chance = if self.related { 0.9 } else { 0.6 };
        match edge {
            _ if self.related && !values.is_empty() => {}
            Some(Edge::Smallest | Edge::Shortest) => return range.min,
            Some(Edge::Largest | Edge::Longest) => return range.max,
            _ => {}
        }
        // Un objetivo que está en el arreglo, o que es la suma de dos, prueba más que uno al azar.
        let numbers: Vec<i64> = values
            .iter()
            .rev()
            .find_map(Value::as_array)
            .map(|items| items.iter().filter_map(Value::long_value).collect())
            .unwrap_or_default();
        if !numbers.is_empty() && self.rng.next_double() < chance {
            let mut pick = || numbers[self.rng.next_int(numbers.len() as i32) as usize];
            let (a, b) = (pick(), pick());
            let candidate = match self.rng.next_int(if self.related { 6 } else { 3 }) {
                0 => a,
                1 | 3.. => a + b,
                _ => numbers.len() as i64,
            };
            if (range.min..=range.max).contains(&candidate) {
                return candidate;
            }
        }
        if group == Group::Large {
            let span = (range.max - range.min) / 10;
            return self.within(Range::new(range.max - span, range.max));
        }
        let window = self.window(range, group, edge, 0);
        self.within(window)
    }

    fn booleans(&mut self, size: usize, edge: Option<Edge>) -> Vec<Value> {
        (0..size)
            .map(|_| match edge {
                Some(Edge::Equal | Edge::Largest) => true.into(),
                Some(Edge::Smallest) => false.into(),
                _ => self.rng.next_boolean().into(),
            })
            .collect()
    }

    fn words(&mut self, i: usize, size: usize, group: Group, edge: Option<Edge>) -> Vec<String> {
        let range = self.limits[i].length.unwrap_or(NONE);
        let mut words: Vec<String> = Vec::with_capacity(size);
        for _ in 0..size {
            // Palabras repetidas, con el mismo comienzo o con las mismas letras.
            let known = words.len() as i32;
            let word = if known > 0 && (edge == Some(Edge::Equal) || self.rng.next_double() < 0.3) {
                let word = words[self.rng.next_int(known) as usize].clone();
                if edge == Some(Edge::Equal) {
                    word
                } else {
                    self.variation(i, &word)
                }
            } else {
                let own = self.rng.next_double();
                // En un caso grande crece el arreglo; las palabras varían de longitud.
                let group = if group == Group::Large {
                    Group::Small
                } else {
                    group
                };
                let length = self.size(range, group, edge, own, false);
                self.text(i, length, edge)
            };
            words.push(word);
        }
        words
    }

    fn integers(&mut self, i: usize, size: usize, group: Group, edge: Option<Edge>) -> Vec<Value> {
        let limit = &self.limits[i];
        let (sorted, unique) = (limit.sorted, limit.unique);
        let range = limit.value.unwrap_or(NONE);
        let needed = if unique { size } else { 0 };
        let window = self.window(range, group, edge, needed);
        let mut numbers = if unique {
            self.distinct(window, size)
        } else {
            self.numbers(window, size, edge)
        };
        if sorted || edge == Some(Edge::Sorted) {
            numbers.sort_unstable();
        } else if edge == Some(Edge::Reversed) {
            numbers.sort_unstable();
            numbers.reverse();
        }
        numbers.into_iter().map(Value::from).collect()
    }

    fn numbers(&mut self, range: Range, size: usize, edge: Option<Edge>) -> Vec<i64> {
        let one = self.within(range);
        (0..size)
            .map(|i| match edge {
                Some(Edge::Equal) => one,
                Some(Edge::Extremes) if self.rng.next_boolean() => range.min,
                Some(Edge::Extremes) => range.max,
                // Negativos y positivos alternados, si el rango tiene de los dos.
                Some(Edge::Mixed) if range.min < 0 && range.max > 0 => {
                    if i % 2 == 0 {
                        self.within(Range::new(range.min, -1))
                    } else {
                        self.within(Range::new(1, range.max))
                    }
                }
                _ => self.within(range),
            })
            .collect()
    }

    /// Valores distintos en orden aleatorio.
    fn distinct(&mut self, range: Range, size: usize) -> Vec<i64> {
        let span = range.max - range.min + 1;
        if span < 4 * size as i64 {
            let mut all: Vec<i64> = (range.min..=range.max).collect();
            self.shuffle(&mut all);
            all.truncate(size);
            return all;
        }
        let mut seen = HashSet::with_capacity(size);
        let mut out = Vec::with_capacity(size);
        while out.len() < size {
            let value = self.within(range);
            if seen.insert(value) {
                out.push(value);
            }
        }
        out
    }

    fn shuffle<T>(&mut self, items: &mut [T]) {
        for i in (1..items.len()).rev() {
            items.swap(i, self.rng.next_int(i as i32 + 1) as usize);
        }
    }

    fn letter(&mut self, i: usize, among: usize) -> char {
        let letters = &self.alphabets[i];
        let count = letters.len().min(among).max(1) as i32;
        let at = self.rng.next_int(count) as usize;
        self.alphabets[i].get(at).copied().unwrap_or('a')
    }

    fn text(&mut self, i: usize, size: usize, edge: Option<Edge>) -> String {
        // Con pocas letras aparecen repetidas y palíndromos.
        let among = match edge {
            Some(Edge::Equal) => 1,
            Some(Edge::Extremes) => 2,
            Some(_) => usize::MAX,
            None if self.rng.next_double() < 0.5 => 4,
            None => usize::MAX,
        };
        let offset = self.rng.next_int(self.alphabets[i].len().max(1) as i32) as usize;
        let mut text: Vec<char> = (0..size)
            .map(|_| {
                if edge == Some(Edge::Equal) {
                    self.alphabets[i].get(offset).copied().unwrap_or('a')
                } else {
                    self.letter(i, among)
                }
            })
            .collect();
        match edge {
            Some(Edge::Sorted) => text.sort_unstable(),
            Some(Edge::Reversed) => {
                text.sort_unstable();
                text.reverse();
            }
            Some(Edge::Mixed) => {
                for k in 0..text.len() / 2 {
                    let mirror = text.len() - 1 - k;
                    text[mirror] = text[k];
                }
            }
            _ => {}
        }
        text.into_iter().collect()
    }

    fn earlier<'v>(&self, i: usize, values: &'v [Value]) -> Option<&'v Value> {
        let kind = self.limits[i].kind;
        let at = self.limits[..i].iter().rposition(|l| l.kind == kind)?;
        values.get(at)
    }

    /// Un texto parecido a otro, dentro de los límites del parámetro: igual, desordenado, un trozo o con un cambio.
    fn variation(&mut self, i: usize, text: &str) -> String {
        let range = self.limits[i].length.unwrap_or(NONE);
        let (min, max) = (range.min as usize, range.max as usize);
        let mut letters: Vec<char> = text.chars().collect();
        letters.truncate(max);
        match self.rng.next_int(4) {
            0 => {}
            1 => self.shuffle(&mut letters),
            2 if letters.len() > min.max(1) => {
                let size =
                    self.within(Range::new(min.max(1) as i64, letters.len() as i64)) as usize;
                let start = self.rng.next_int((letters.len() - size + 1) as i32) as usize;
                letters = letters[start..start + size].to_vec();
            }
            _ if !letters.is_empty() => {
                let at = self.rng.next_int(letters.len() as i32) as usize;
                letters[at] = self.letter(i, usize::MAX);
            }
            _ => {}
        }
        // Lo heredado puede usar letras que este parámetro no admite.
        for letter in &mut letters {
            if !self.alphabets[i].contains(letter) {
                *letter = self.alphabets[i].first().copied().unwrap_or('a');
            }
        }
        while letters.len() < min {
            letters.push(self.letter(i, usize::MAX));
        }
        letters.into_iter().collect()
    }

    /// El recorrido por niveles de un árbol con esos valores. Los de borde pueden ser una sola rama.
    fn tree(&mut self, values: &[Value], edge: Option<Edge>) -> Vec<Value> {
        let mut out = Vec::with_capacity(values.len() * 2);
        let mut rest = values.iter();
        out.extend(rest.next().cloned());
        // Huecos del nivel en curso: cada nodo puesto abre dos.
        let mut open = usize::from(!values.is_empty());
        while rest.len() > 0 {
            let mut placed = 0;
            for parent in 0..open {
                for side in [0, 1] {
                    let last = parent + 1 == open && side == 1 && placed == 0;
                    let put = last
                        || match edge {
                            Some(Edge::Sorted) => side == 1,
                            Some(Edge::Reversed) => side == 0,
                            Some(Edge::Equal | Edge::Longest) => true,
                            _ => self.rng.next_double() < 0.75,
                        };
                    match (put, put.then(|| rest.next()).flatten()) {
                        (true, Some(value)) => {
                            out.push(value.clone());
                            placed += 1;
                        }
                        (true, None) => break,
                        _ => out.push(Value::Null),
                    }
                }
            }
            open = placed;
        }
        while out.last() == Some(&Value::Null) {
            out.pop();
        }
        out
    }
}

#[cfg(test)]
mod tests {
    use super::fnv1a;

    /// Vectores publicados con el algoritmo.
    #[test]
    fn la_huella_de_una_entrada_no_depende_de_la_version_de_rust() {
        assert_eq!(fnv1a(""), 0xcbf2_9ce4_8422_2325);
        assert_eq!(fnv1a("a"), 0xaf63_dc4c_8601_ec8c);
        assert_eq!(fnv1a("foobar"), 0x8594_4171_f739_67e8);
    }
}
