fn main() {
    #[cfg(windows)]
    {
        let mut res = winres::WindowsResource::new();
        if std::path::Path::new("assets/app.ico").exists() {
            res.set_icon("assets/app.ico");
        }
        res.set("ProductName", "XUPER TV");
        res.set("FileDescription", "XUPER TV para Windows");
        res.set("LegalCopyright", "XUPER TV");
        let _ = res.compile();
    }
}
