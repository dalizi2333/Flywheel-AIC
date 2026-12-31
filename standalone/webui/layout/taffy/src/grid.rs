//! The fixed-size row ABI remains unchanged. Only nodes carrying Grid
//! properties consume the optional stream produced by css-grid.js.
use taffy::prelude::*;
use taffy::{DetailedGridTracksInfo, GridTemplateArea, GridTemplateAreas, GridTemplateRepetition};

pub(super) const MAX_WORDS: usize = 1 << 20;
const MAX_TRACKS: usize = 1024;
type Template = (Vec<GridTemplateComponent<String>>, Vec<Vec<String>>);

pub(super) struct Reader<'a>(pub &'a [f32]);

impl Reader<'_> {
    fn number(&mut self) -> Option<f32> {
        let (&value, rest) = self.0.split_first()?;
        self.0 = rest;
        value.is_finite().then_some(value)
    }

    fn integer(&mut self, limit: usize) -> Option<usize> {
        let value = self.number()?;
        let result = value as usize;
        (result <= limit && result as f32 == value).then_some(result)
    }

    fn name(&mut self) -> Option<String> {
        let count = self.integer(256)?;
        let mut units = Vec::with_capacity(count);
        for _ in 0..count {
            units.push(self.integer(u16::MAX as usize)? as u16);
        }
        String::from_utf16(&units).ok().filter(|s| !s.is_empty())
    }

    fn placement(&mut self) -> Option<GridPlacement> {
        let kind = self.integer(4)?;
        if kind == 0 {
            return Some(auto());
        }
        let value = self.number()?;
        let index = value as i16;
        if index as f32 != value || value.abs() > (MAX_TRACKS + 1) as f32 {
            return None;
        }
        match kind {
            1 if index != 0 => Some(line(index)),
            2 if index > 0 => Some(span(index as u16)),
            3 => Some(GridPlacement::NamedLine(self.name()?, index)),
            4 if index >= 0 => Some(GridPlacement::NamedSpan(self.name()?, index as u16)),
            _ => None,
        }
    }

    fn track(&mut self) -> Option<TrackSizingFunction> {
        let min_kind = self.integer(4)?;
        let a = self.number()?;
        let max_kind = self.integer(7)?;
        let b = self.number()?;
        if a < 0.0 || b < 0.0 {
            return None;
        }
        let min = match min_kind {
            1 => length(a),
            2 => percent(a),
            3 => min_content(),
            4 => max_content(),
            _ => auto(),
        };
        let max = match max_kind {
            1 => length(b),
            2 => percent(b),
            3 => min_content(),
            4 => max_content(),
            5 => fr(b),
            6 => fit_content(length(b)),
            7 => fit_content(percent(b)),
            _ => auto(),
        };
        Some(minmax(min, max))
    }

    fn tracks(&mut self) -> Option<Vec<TrackSizingFunction>> {
        let count = self.integer(MAX_TRACKS)?;
        (0..count).map(|_| self.track()).collect()
    }

    fn names(&mut self, tracks: usize) -> Option<Vec<Vec<String>>> {
        let count = self.integer(tracks + 1)?;
        if count != 0 && count != tracks + 1 {
            return None;
        }
        (0..count)
            .map(|_| {
                let n = self.integer(256)?;
                (0..n).map(|_| self.name()).collect()
            })
            .collect()
    }

    fn template(&mut self) -> Option<Template> {
        let n = self.integer(MAX_TRACKS)?;
        let mut template = Vec::with_capacity(n);
        let mut expanded = 0;
        let mut automatic = false;
        for _ in 0..n {
            let code = self.number()?;
            if code == 0.0 {
                template.push(GridTemplateComponent::Single(self.track()?));
                expanded += 1;
                continue;
            }
            let tracks = self.tracks()?;
            if tracks.is_empty() {
                return None;
            }
            let count = match code {
                -1.0 if !automatic => RepetitionCount::AutoFill,
                -2.0 if !automatic => RepetitionCount::AutoFit,
                v if v >= 1.0 && v <= MAX_TRACKS as f32 && v.fract() == 0.0 => {
                    RepetitionCount::Count(v as u16)
                }
                _ => return None,
            };
            automatic |= code < 0.0;
            expanded += tracks.len() * (code.max(1.0) as usize);
            let line_names = self.names(tracks.len())?;
            template.push(GridTemplateComponent::Repeat(GridTemplateRepetition {
                count,
                tracks,
                line_names,
            }));
        }
        if expanded > MAX_TRACKS {
            return None;
        }
        Some((template, self.names(n)?))
    }

    pub(super) fn style(&mut self, style: &mut Style) -> Option<()> {
        let justify = self.integer(5)? as u32;
        style.justify_self = (justify != 0).then(|| super::align(justify));
        style.grid_column = Line {
            start: self.placement()?,
            end: self.placement()?,
        };
        style.grid_row = Line {
            start: self.placement()?,
            end: self.placement()?,
        };
        if style.display != Display::Grid {
            return Some(());
        }
        style.justify_items = super::align(self.integer(5)? as u32);
        style.grid_auto_flow = match self.integer(3)? {
            1 => GridAutoFlow::Column,
            2 => GridAutoFlow::RowDense,
            3 => GridAutoFlow::ColumnDense,
            _ => GridAutoFlow::Row,
        };
        (
            style.grid_template_columns,
            style.grid_template_column_names,
        ) = self.template()?;
        (style.grid_template_rows, style.grid_template_row_names) = self.template()?;
        style.grid_auto_columns = self.tracks()?;
        style.grid_auto_rows = self.tracks()?;
        let rows = self.integer(MAX_TRACKS)?;
        if rows > 0 {
            let cols = self.integer(MAX_TRACKS)?;
            let count = self.integer(rows * cols)?;
            let mut areas = Vec::new();
            for _ in 0..count {
                let area = GridTemplateArea {
                    name: self.name()?,
                    row_start: self.integer(rows + 1)? as u16,
                    row_end: self.integer(rows + 1)? as u16,
                    column_start: self.integer(cols + 1)? as u16,
                    column_end: self.integer(cols + 1)? as u16,
                };
                if area.row_start == 0
                    || area.column_start == 0
                    || area.row_start >= area.row_end
                    || area.column_start >= area.column_end
                {
                    return None;
                }
                areas.push(area);
            }
            style.grid_template_areas = Some(GridTemplateAreas {
                areas,
                row_count: rows as u16,
                column_count: cols as u16,
            });
        }
        Some(())
    }
}

// Read back the actual used track sizes, including implicit and collapsed
// tracks. Only named lines need a payload beyond these widths/heights.
pub(super) fn write_tracks(out: &mut Vec<f32>, axis: &DetailedGridTracksInfo) -> Option<()> {
    out.push(axis.positions.len() as f32);
    for pos in &axis.positions {
        let length = pos.end - pos.start;
        if !length.is_finite() {
            return None;
        }
        out.push(length.max(0.0));
    }
    let offset = out.len();
    out.push(0.0);
    for (index, names) in axis.iter_line_names().enumerate() {
        if names.is_empty() {
            continue;
        }
        out[offset] += 1.0;
        out.push(index as f32);
        out.push(names.len() as f32);
        for name in names {
            out.push(name.encode_utf16().count() as f32);
            out.extend(name.encode_utf16().map(f32::from));
            if out.len() > MAX_WORDS {
                return None;
            }
        }
    }
    (out.len() <= MAX_WORDS).then_some(())
}
