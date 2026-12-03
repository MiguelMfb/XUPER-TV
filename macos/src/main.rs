mod crypto;
mod portal;
mod proxy;
mod sports;
mod state;
mod ui;

use proxy::LocalServer;
use tao::{
    dpi::LogicalSize,
    event::{Event, WindowEvent},
    event_loop::{ControlFlow, EventLoop},
    window::{Fullscreen, WindowBuilder},
};
use wry::WebViewBuilder;

#[cfg(target_os = "macos")]
fn setup_macos_menu() -> muda::Menu {
    use muda::{Menu, PredefinedMenuItem, Submenu};

    let menu = Menu::new();

    let app_menu = Submenu::new("XUPER TV", true);
    let _ = app_menu.append_items(&[
        &PredefinedMenuItem::about(Some("Acerca de XUPER TV"), None),
        &PredefinedMenuItem::separator(),
        &PredefinedMenuItem::hide(Some("Ocultar XUPER TV")),
        &PredefinedMenuItem::hide_others(Some("Ocultar otros")),
        &PredefinedMenuItem::show_all(Some("Mostrar todo")),
        &PredefinedMenuItem::separator(),
        &PredefinedMenuItem::quit(Some("Salir de XUPER TV")),
    ]);

    let edit_menu = Submenu::new("Editar", true);
    let _ = edit_menu.append_items(&[
        &PredefinedMenuItem::undo(Some("Deshacer")),
        &PredefinedMenuItem::redo(Some("Rehacer")),
        &PredefinedMenuItem::separator(),
        &PredefinedMenuItem::cut(Some("Cortar")),
        &PredefinedMenuItem::copy(Some("Copiar")),
        &PredefinedMenuItem::paste(Some("Pegar")),
        &PredefinedMenuItem::select_all(Some("Seleccionar todo")),
    ]);

    let window_menu = Submenu::new("Ventana", true);
    let _ = window_menu.append_items(&[
        &PredefinedMenuItem::fullscreen(Some("Pantalla completa")),
        &PredefinedMenuItem::minimize(Some("Minimizar")),
        &PredefinedMenuItem::close_window(Some("Cerrar ventana")),
    ]);

    let _ = menu.append_items(&[&app_menu, &edit_menu, &window_menu]);
    menu.init_for_nsapp();
    menu
}

fn main() {
    let (port, _server) = match LocalServer::start() {
        Ok(res) => res,
        Err(err) => {
            eprintln!("XUPER TV error: {err}");
            return;
        }
    };

    let event_loop = EventLoop::new();

    #[cfg(target_os = "macos")]
    let _macos_menu = setup_macos_menu();

    let window = WindowBuilder::new()
        .with_title("XUPER TV")
        .with_inner_size(LogicalSize::new(1280.0, 780.0))
        .with_min_inner_size(LogicalSize::new(860.0, 540.0))
        .build(&event_loop)
        .expect("No se pudo crear la ventana de XUPER TV en macOS");

    let start_url = format!("http://127.0.0.1:{port}/");

    #[allow(unused_mut)]
    let mut webview_builder = WebViewBuilder::new()
        .with_url(&start_url)
        .with_autoplay(true)
        .with_devtools(cfg!(debug_assertions));

    #[cfg(target_os = "macos")]
    {
        webview_builder = webview_builder.with_back_forward_navigation_gestures(false);
    }

    let _webview = webview_builder
        .build(&window)
        .expect("No se pudo inicializar WKWebView en macOS");

    let mut is_fullscreen = false;
    event_loop.run(move |event, _, control_flow| {
        *control_flow = ControlFlow::Wait;
        match event {
            Event::WindowEvent {
                event: WindowEvent::CloseRequested,
                ..
            } => *control_flow = ControlFlow::Exit,
            Event::Reopen {
                has_visible_windows,
                ..
            } => {
                if !has_visible_windows {
                    window.set_visible(true);
                }
                window.set_focus();
            }
            Event::WindowEvent {
                event: WindowEvent::KeyboardInput { event: key_ev, .. },
                ..
            } => {
                if key_ev.state == tao::event::ElementState::Pressed
                    && key_ev.logical_key == tao::keyboard::Key::F11
                {
                    is_fullscreen = !is_fullscreen;
                    window.set_fullscreen(if is_fullscreen {
                        Some(Fullscreen::Borderless(None))
                    } else {
                        None
                    });
                }
            }
            _ => {}
        }
    });
}
