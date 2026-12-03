#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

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

fn main() {
    let (port, _server) = match LocalServer::start() {
        Ok(res) => res,
        Err(err) => {
            eprintln!("XUPER TV error: {err}");
            return;
        }
    };

    let event_loop = EventLoop::new();
    let window = WindowBuilder::new()
        .with_title("XUPER TV")
        .with_inner_size(LogicalSize::new(1280.0, 760.0))
        .with_min_inner_size(LogicalSize::new(860.0, 540.0))
        .build(&event_loop)
        .expect("No se pudo crear la ventana de XUPER TV");

    let start_url = format!("http://127.0.0.1:{port}/");

    let _webview = WebViewBuilder::new()
        .with_url(&start_url)
        .with_autoplay(true)
        .with_devtools(cfg!(debug_assertions))
        .build(&window)
        .expect("No se pudo inicializar WebView2 en Windows");

    let mut is_fullscreen = false;
    event_loop.run(move |event, _, control_flow| {
        *control_flow = ControlFlow::Wait;
        match event {
            Event::WindowEvent {
                event: WindowEvent::CloseRequested,
                ..
            } => *control_flow = ControlFlow::Exit,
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
