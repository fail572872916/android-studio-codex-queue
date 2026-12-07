package local.acp.diagnostics;

import javax.swing.*;
import java.awt.Image;
import java.awt.datatransfer.*;
import java.awt.event.InputEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.*;

/** Prefer the native file-list flavor over Explorer's optional text representation. */
final class FilePasteHandler extends TransferHandler {
    private final TransferHandler text;
    private final Predicate<List<Path>> add;
    private final Consumer<String> notice;
    private final Supplier<Path> clipboardDirectory;
    FilePasteHandler(TransferHandler text,Predicate<List<Path>> add,Consumer<String> notice,Supplier<Path> clipboardDirectory){this.text=text;this.add=add;this.notice=notice;this.clipboardDirectory=clipboardDirectory;}
    private static boolean files(DataFlavor[] flavors){return Arrays.asList(flavors).contains(DataFlavor.javaFileListFlavor);}
    private boolean read(Transferable t){
        try{
            Object raw=t.getTransferData(DataFlavor.javaFileListFlavor);if(!(raw instanceof List<?> list))throw new IOException();
            var paths=new ArrayList<Path>();for(Object value:list){if(!(value instanceof File f))throw new IOException();paths.add(f.toPath());}
            return add.test(paths);
        }catch(UnsupportedFlavorException|IOException|RuntimeException ex){notice.accept("无法读取所选文件，请用「添加文件」。");return false;}
    }
    private boolean image(DataFlavor[] flavors){return clipboardDirectory.get()!=null&&Arrays.asList(flavors).contains(DataFlavor.imageFlavor);}
    private boolean readImage(Transferable transferable){
        Path file;
        try {
            if (!(transferable.getTransferData(DataFlavor.imageFlavor) instanceof Image image)) {
                notice.accept("无法读取剪贴板图片，请保存后用「添加文件」。");
                return false;
            }
            file = ClipboardImages.save(clipboardDirectory.get(), image);
        } catch (UnsupportedFlavorException | IOException | RuntimeException error) {
            notice.accept("无法粘贴图片。请尝试缩小截图，或保存后用「添加文件」。");
            return false;
        }
        if (!add.test(List.of(file))) {
            ClipboardImages.discard(file);
            return false;
        }
        return true;
    }
    @Override public boolean canImport(TransferSupport s){return s.getComponent().isEnabled()&&(files(s.getDataFlavors())||image(s.getDataFlavors())||text.canImport(s));}
    @Override public boolean importData(TransferSupport s){if(!s.getComponent().isEnabled())return false;var flavors=s.getDataFlavors();if(files(flavors))return read(s.getTransferable());if(image(flavors))return readImage(s.getTransferable());return text.importData(s);}
    @Override public boolean canImport(JComponent c,DataFlavor[] f){return c.isEnabled()&&(files(f)||image(f)||text.canImport(c,f));}
    @Override public boolean importData(JComponent c,Transferable t){if(!c.isEnabled())return false;var flavors=t.getTransferDataFlavors();if(files(flavors))return read(t);if(image(flavors))return readImage(t);return text.importData(c,t);}
    @Override public void exportToClipboard(JComponent c,Clipboard b,int a){text.exportToClipboard(c,b,a);}
    @Override public void exportAsDrag(JComponent c,InputEvent e,int a){text.exportAsDrag(c,e,a);}
    @Override public int getSourceActions(JComponent c){return text.getSourceActions(c);}
}
