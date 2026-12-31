//! Headless capability check, compiled separately from the WebUI runtime.
use std::cell::RefCell;

use anyrender::{Paint, Scene, recording::RenderCommand};
use blitz_dom::{DocumentConfig, build_single_font_ctx};
use blitz_html::HtmlDocument;
use blitz_traits::shell::Viewport;

const HTML: &str = r#"
<!doctype html>
<style>
    html, body { margin: 0 }
    #row { display: flex; width: 100%; height: 36px; gap: 4px }
    #row > .card { background: #f00; width: 25%; border-radius: 4px }
    #label { flex: 1; background: #00f; color: white; font: 16px monospace }
</style>
<div id="row"><div id="tile" class="card"></div><div id="label">ABC</div></div>
"#;

thread_local! {
    static FONT: RefCell<Vec<u8>> = const { RefCell::new(Vec::new()) };
    static DOCUMENT: RefCell<Option<HtmlDocument>> = const { RefCell::new(None) };
}

// The caller provides a local TTF at runtime. Fonts do not enter the binary or repository.
#[unsafe(no_mangle)]
pub extern "C" fn font(length: usize) -> *mut u8 {
    FONT.with(|bytes| {
        if !(1..=16 * 1024 * 1024).contains(&length) {
            return std::ptr::null_mut();
        }
        let mut bytes = bytes.borrow_mut();
        bytes.resize(length, 0);
        bytes.as_mut_ptr()
    })
}

#[unsafe(no_mangle)]
pub extern "C" fn probe(width: u32, expanded: u32) -> u32 {
    let viewport = Viewport {
        window_size: (width, 96),
        ..Default::default()
    };
    DOCUMENT.with_borrow_mut(|slot| {
        if let Some(doc) = slot {
            doc.set_viewport(viewport);
            let Some(tile) = doc.get_element_by_id("tile") else {
                return 0;
            };
            let mut changes = doc.mutate();
            if expanded != 0 {
                changes.set_style_property(tile, "width", "37.5%");
            } else {
                changes.remove_style_property(tile, "width");
            }
        } else {
            let config = DocumentConfig {
                viewport: Some(viewport),
                font_ctx: Some(FONT.with_borrow(|bytes| build_single_font_ctx(bytes))),
                ..Default::default()
            };
            *slot = Some(HtmlDocument::from_html(HTML, config));
        }
        paint(slot.as_mut().unwrap(), width, expanded != 0)
    })
}

#[unsafe(no_mangle)]
pub extern "C" fn release() {
    DOCUMENT.with_borrow_mut(|slot| *slot = None);
    FONT.with_borrow_mut(|bytes| *bytes = Vec::new());
}

fn paint(doc: &mut HtmlDocument, width: u32, expanded: bool) -> u32 {
    doc.resolve_at_time_origin();
    let Some(tile) = doc.get_element_by_id("tile") else {
        return 0;
    };
    let Some(label) = doc.get_element_by_id("label") else {
        return 0;
    };
    let tile = doc.get_node(tile).unwrap().final_layout();
    let label = doc.get_node(label).unwrap().final_layout();
    let mut flags = 1;
    let w = width as f32;
    let expected = w * if expanded { 0.375 } else { 0.25 };
    if tile.size.width == expected
        && tile.size.height == 36.0
        && label.location.x == expected + 4.0
        && label.size.width == w - expected - 4.0
    {
        flags |= 2;
    }
    let mut scene = Scene::default();
    blitz_paint::paint_scene(&mut scene, doc, 1.0, width, 96, 0, 0);
    let mut fills = 0;
    let mut glyphs = 0;
    for command in &scene.commands {
        match command {
            RenderCommand::Fill(fill) => {
                fills += 1;
                if let Paint::Solid(color) = &fill.brush {
                    let [r, g, b, a] = color.components;
                    if r > 0.99 && g < 0.01 && b < 0.01 && a > 0.99 {
                        flags |= 4;
                    }
                    if b > 0.99 && g < 0.01 && r < 0.01 && a > 0.99 {
                        flags |= 8;
                    }
                }
            }
            RenderCommand::GlyphRun(run) => {
                glyphs += run.glyphs.iter().filter(|g| g.id != 0).count() as u32;
            }
            _ => {}
        }
    }
    flags | (fills << 8) | (glyphs << 16) | ((scene.commands.len() as u32) << 24)
}
