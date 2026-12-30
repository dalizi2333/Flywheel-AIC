//! The caller borrows only the two contiguous frame buffers. Rust owns the tree,
//! the allocation sizes and every pointer. See ../../README.md for the row format.
use std::cell::RefCell;
use std::ptr::null_mut;

use taffy::prelude::*;

type Row = [f32; 32];
type BoxRect = [f32; 4];
const MAX_NODES: usize = 16_384;
const MAX_DEPTH: u8 = 48;
const ABSOLUTE: u32 = 1;
const HIDDEN: u32 = 2;
const MEASURE: u32 = 4;
const BLOCK: u32 = 8;
const CONTENT_BOX: u32 = 16;
const WRAP: u32 = 32;
const WRAP_REVERSE: u32 = 64;
const STATIC: u32 = 128;
const FIXED: u32 = 256;

#[derive(Default)]
struct Frame {
    rows: Vec<Row>,
    boxes: Vec<BoxRect>,
}

thread_local! {
    static FRAME: RefCell<Frame> = RefCell::default();
}

#[unsafe(no_mangle)]
pub extern "C" fn input(count: usize) -> *mut Row {
    FRAME.with(|cell| {
        let Ok(mut frame) = cell.try_borrow_mut() else {
            return null_mut();
        };
        if !(1..=MAX_NODES).contains(&count) {
            frame.rows.clear();
            return null_mut();
        }
        frame.rows.resize(count, [0.0; 32]);
        frame.rows.as_mut_ptr()
    })
}

#[unsafe(no_mangle)]
pub extern "C" fn layout(width: f32, height: f32) -> *mut BoxRect {
    FRAME.with(|cell| {
        let Ok(mut frame) = cell.try_borrow_mut() else {
            return null_mut();
        };
        let Frame { rows, boxes } = &mut *frame;
        if rows.is_empty()
            || !width.is_finite()
            || !height.is_finite()
            || width <= 0.0
            || height <= 0.0
        {
            return null_mut();
        }
        boxes.resize(rows.len(), [0.0; 4]);
        if compute(rows, boxes, width, height).is_some() {
            boxes.as_mut_ptr()
        } else {
            null_mut()
        }
    })
}

#[unsafe(no_mangle)]
pub extern "C" fn release() {
    FRAME.with(|cell| {
        if let Ok(mut frame) = cell.try_borrow_mut() {
            *frame = Frame::default();
        }
    })
}

fn compute(rows: &[Row], boxes: &mut [BoxRect], width: f32, height: f32) -> Option<()> {
    let mut tree = TaffyTree::<usize>::with_capacity(rows.len());
    tree.disable_rounding();
    let mut nodes = Vec::with_capacity(rows.len());
    let mut depths = Vec::with_capacity(rows.len());
    for (index, row) in rows.iter().enumerate() {
        if row.iter().enumerate().any(|(slot, value)| {
            value.is_infinite() || (value.is_nan() && !matches!(slot, 9..=15 | 22..=29))
        }) {
            return None;
        }
        let mut style = style(row);
        let parent = row[0] as usize;
        let depth = if index == 0 {
            if row[0] != -1.0 {
                return None;
            }
            if row[9].is_nan() {
                style.size.width = length(root_size(row, width, width, 18));
            }
            if row[10].is_nan() {
                style.size.height = length(root_size(row, width, height, 19));
            }
            0
        } else {
            if parent >= index || parent as f32 != row[0] {
                return None;
            }
            depths[parent] + 1
        };
        if depth > MAX_DEPTH {
            return None;
        }
        let node = if row[1] as u32 & MEASURE != 0 {
            tree.new_leaf_with_context(style, index).ok()?
        } else {
            tree.new_leaf(style).ok()?
        };
        if index > 0 {
            tree.add_child(nodes[parent], node).ok()?;
        }
        nodes.push(node);
        depths.push(depth);
    }

    let viewport = Size {
        width: AvailableSpace::Definite(width),
        height: AvailableSpace::Definite(height),
    };
    tree.compute_layout_with_measure(nodes[0], viewport, |inputs, _, context, style| {
        taffy::compute_leaf_layout(
            inputs,
            style,
            |_, _| 0.0,
            |known, available| match context {
                Some(index) => measure_leaf(*index, known, available),
                None => Size::ZERO,
            },
        )
    })
    .ok()?;

    // Each parent precedes its descendants, so no recursive coordinate walk is needed.
    for (index, node) in nodes.into_iter().enumerate() {
        let layout = tree.layout(node).ok()?;
        let mut x = layout.location.x;
        let mut y = layout.location.y;
        if index > 0 {
            // Taffy hoists out-of-flow locations to the containing block. Keep
            // the original DOM tree so static positions and display:none work.
            let mut parent = rows[index][0] as usize;
            let flags = rows[index][1] as u32;
            if flags & FIXED != 0 {
                parent = 0;
            } else if flags & ABSOLUTE != 0 {
                while parent != 0 && rows[parent][1] as u32 & STATIC != 0 {
                    parent = rows[parent][0] as usize;
                }
            }
            x += boxes[parent][0];
            y += boxes[parent][1];
        }
        boxes[index] = [x, y, layout.size.width, layout.size.height];
        if !boxes[index].iter().all(|v| v.is_finite()) {
            return None;
        }
    }
    Some(())
}

// Fill an auto-sized root's margin box. CSS resolves percentages on both
// padding and margin against the containing block's inline size.
fn root_size(row: &Row, width: f32, extent: f32, side: usize) -> f32 {
    let resolve = |slot: usize| {
        if row[slot].is_nan() {
            0.0
        } else if row[8] as u32 & (1 << (slot - 9)) != 0 {
            row[slot] * width
        } else {
            row[slot]
        }
    };
    let padding = if row[1] as u32 & CONTENT_BOX != 0 {
        resolve(side) + resolve(side + 2)
    } else {
        0.0
    };
    (extent - resolve(side + 4) - resolve(side + 6) - padding).max(0.0)
}

fn style(row: &Row) -> Style {
    let flags = row[1] as u32;
    let percentages = row[8] as u32;
    let unit = |i: usize| -> LengthPercentage {
        if percentages & (1 << (i - 9)) != 0 {
            percent(row[i])
        } else {
            length(row[i])
        }
    };
    let optional = |i: usize| -> LengthPercentageAuto {
        if row[i].is_nan() {
            auto()
        } else {
            unit(i).into()
        }
    };
    let rect = |i| Rect {
        left: optional(i),
        top: optional(i + 1),
        right: optional(i + 2),
        bottom: optional(i + 3),
    };
    let align = |v: f32| match v as u32 {
        1 => AlignItems::FLEX_START,
        2 => AlignItems::FLEX_END,
        3 => AlignItems::CENTER,
        4 => AlignItems::STRETCH,
        5 => AlignItems::BASELINE,
        _ => AlignItems::NORMAL,
    };
    let distribute = |v: f32| match v as u32 {
        1 => AlignContent::FLEX_START,
        2 => AlignContent::FLEX_END,
        3 => AlignContent::CENTER,
        4 => AlignContent::SPACE_BETWEEN,
        5 => AlignContent::SPACE_AROUND,
        6 => AlignContent::SPACE_EVENLY,
        7 => AlignContent::STRETCH,
        _ => AlignContent::NORMAL,
    };
    Style {
        display: if flags & HIDDEN != 0 {
            Display::None
        } else if flags & BLOCK != 0 {
            Display::Block
        } else {
            Display::Flex
        },
        position: if flags & FIXED != 0 {
            Position::Fixed
        } else if flags & ABSOLUTE != 0 {
            Position::Absolute
        } else if flags & STATIC != 0 {
            Position::Static
        } else {
            Position::Relative
        },
        box_sizing: if flags & CONTENT_BOX != 0 {
            BoxSizing::ContentBox
        } else {
            BoxSizing::BorderBox
        },
        flex_wrap: if flags & WRAP_REVERSE != 0 {
            FlexWrap::WrapReverse
        } else if flags & WRAP != 0 {
            FlexWrap::Wrap
        } else {
            FlexWrap::NoWrap
        },
        flex_direction: match row[2] as u32 {
            1 => FlexDirection::Column,
            2 => FlexDirection::RowReverse,
            3 => FlexDirection::ColumnReverse,
            _ => FlexDirection::Row,
        },
        justify_content: distribute(row[3]),
        align_items: align(row[4]),
        align_self: (row[5] != 0.0).then(|| align(row[5])),
        flex_grow: row[6],
        flex_shrink: row[7],
        size: Size {
            width: optional(9).into(),
            height: optional(10).into(),
        },
        min_size: Size {
            width: optional(11),
            height: optional(12),
        },
        max_size: Size {
            width: optional(13),
            height: optional(14),
        },
        flex_basis: optional(15).into(),
        gap: Size {
            width: unit(16),
            height: unit(17),
        },
        padding: Rect {
            left: unit(18),
            top: unit(19),
            right: unit(20),
            bottom: unit(21),
        },
        margin: rect(22),
        inset: rect(26),
        aspect_ratio: (row[30] > 0.0).then_some(row[30]),
        align_content: distribute(row[31]),
        ..Default::default()
    }
}

#[link(wasm_import_module = "flywheel")]
unsafe extern "C" {
    fn measure(
        index: usize,
        known_width: f32,
        known_height: f32,
        available_width: f32,
        available_height: f32,
        out: *mut f32,
    );
}

fn measure_leaf(
    index: usize,
    known: Size<Option<f32>>,
    available: Size<AvailableSpace>,
) -> Size<f32> {
    if let (Some(width), Some(height)) = (known.width, known.height) {
        return Size { width, height };
    }
    let encode = |value: AvailableSpace| match value {
        AvailableSpace::Definite(v) => v,
        AvailableSpace::MinContent => f32::NEG_INFINITY,
        AvailableSpace::MaxContent => f32::INFINITY,
    };
    let mut size = [0.0; 2];
    // SAFETY: bridge.js writes exactly two f32 values synchronously to this stack slot.
    // The JS callback itself receives only numeric sizes and an index, never this pointer.
    unsafe {
        measure(
            index,
            known.width.unwrap_or(f32::NAN),
            known.height.unwrap_or(f32::NAN),
            encode(available.width),
            encode(available.height),
            size.as_mut_ptr(),
        );
    }
    Size {
        width: known.width.unwrap_or(size[0]),
        height: known.height.unwrap_or(size[1]),
    }
}
