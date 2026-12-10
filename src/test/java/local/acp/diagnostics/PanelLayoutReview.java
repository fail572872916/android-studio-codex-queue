package local.acp.diagnostics;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.plaf.*;
import javax.swing.plaf.metal.*;

/** Off-screen, with simulated task data; never starts an IDE or calls an agent. */
public final class PanelLayoutReview {
    static void require(boolean b,String reason){if(!b)throw new AssertionError(reason);}
    static void layout(Container c){c.doLayout();for(var child:c.getComponents())if(child instanceof Container inner)layout(inner);}
    static Rectangle bounds(JComponent c,Component target){return SwingUtilities.convertRectangle(c.getParent(),c.getBounds(),target);}
    static void theme(boolean dark)throws Exception {
        MetalLookAndFeel.setCurrentTheme(new DefaultMetalTheme(){
            ColorUIResource rgb(int c){return new ColorUIResource(c);}
            protected ColorUIResource getPrimary1(){return rgb(dark?0x90b8fa:0x315a9e);}
            protected ColorUIResource getPrimary2(){return rgb(dark?0x45648d:0xbbd5ff);}
            protected ColorUIResource getPrimary3(){return rgb(dark?0x344a66:0xe0ecff);}
            protected ColorUIResource getSecondary1(){return rgb(dark?0x89909b:0x777e89);}
            protected ColorUIResource getSecondary2(){return rgb(dark?0x484e59:0xcdd1d8);}
            protected ColorUIResource getSecondary3(){return rgb(dark?0x2b2d30:0xf7f8fa);}
            protected ColorUIResource getBlack(){return rgb(dark?0xdfe1e5:0x24272c);}
            protected ColorUIResource getWhite(){return rgb(dark?0x202226:0xffffff);}
            public ColorUIResource getControlHighlight(){return rgb(dark?0x464a50:0xffffff);}
        });
        UIManager.setLookAndFeel(new MetalLookAndFeel());
        Color fg=new Color(dark?0xb6bdc7:0x535c69);
        UIManager.put("Label.infoForeground",fg);UIManager.put("Component.borderColor",new Color(dark?0x50545c:0xc8cdd5));
        UIManager.put("Component.successFocusColor",new Color(dark?0x62c294:0x20744d));UIManager.put("Component.warningFocusColor",new Color(dark?0xf0b04e:0x945d0c));
        for(var key:new String[]{"Label.font","Button.font","TextArea.font","List.font","MenuItem.font"})UIManager.put(key,new FontUIResource("Microsoft YaHei UI",Font.PLAIN,13));
    }
    static BufferedImage review(boolean dark,int w,int h,int scale)throws Exception{
        theme(dark);var p=new QueuePanelView();p.setCompose(true,true);p.room.setText("会话：Android 客户端");
        p.status.showDelivery(dark?QueueStyle.Delivery.PAUSED:QueueStyle.Delivery.ON);p.mode.setText(dark?"恢复发送":"暂停后续");
        p.current.setText("检查登录页的表单校验");p.hint.setText(dark?"加入后只暂存，恢复后再发送。":"按顺序自动发送；空闲时加入会直接执行。");
        p.rows(List.of(new SerialQueueState.Row(4,"补充密码为空时的提示","",true),new SerialQueueState.Row(5,"运行登录页的界面测试","",true)));
        p.showStats(new SerialQueueState.Stats(2,1,2,0,0));
        if(dark)p.waiting.setSelectedIndex(1);
        p.input.setText("对照这两个文件，检查登录失败的提示是否一致。");
        // Presentation only: show deterministic example names without touching user files.
        p.attachments.showFiles(List.of(Path.of("Login.kt"),Path.of("strings.xml"),Path.of("Spec.md")));if(h<400)p.attachments.more.doClick(0);
        p.setSize(w,h);for(int n=0;n<3;n++)layout(p);
        var outer=(JScrollPane)p.getComponent(0);var body=(JComponent)outer.getViewport().getView();
        Rectangle room=bounds(p.room,body),keys=bounds(p.shortcut,body),editor=bounds(p.input,body),files=bounds(p.attachments,body),attach=bounds(p.chooseFiles,body),submit=bounds(p.addTask,body),sender=bounds(p.mode,body),current=bounds(p.current,body),list=bounds(p.waiting,body);
        require(room.getMaxY()<=keys.y && keys.getMaxY()<=editor.y && editor.getMaxY()<=files.y && files.getMaxY()<=submit.y,"draft first, with its files below the instruction");
        require(attach.y==submit.y && attach.getMaxX()<submit.x && submit.getMaxY()<=sender.y && sender.getMaxY()<=current.y && current.getMaxY()<=list.y,"distinct file, enqueue, delivery and monitoring controls at "+w+" × "+h);
        require(bounds(p.remove,body).getMaxY()<=list.y && p.remove.getParent().isVisible(),"pending actions stay visible above the list at "+w);
        var counts=bounds(p.statsCounts,body);require(counts.width>=p.statsCounts.getPreferredSize().width && counts.getMaxY()<=current.y,"stats fit above the current task at "+w);
        for(var b:new JButton[]{p.mode,p.more,p.chooseFiles,p.addTask,p.detail,p.edit,p.up,p.down,p.remove,p.statsDetails}){
            if(!b.isVisible()||b.getParent()==p.detail.getParent()&&!p.detail.getParent().isVisible())continue;
            var r=bounds(b,body);require(r.width>=b.getPreferredSize().width && r.x>=0 && r.x+r.width<=body.getWidth(),"clipped button: "+b.getText()+" at "+w+", "+r);
        }
        boolean shortWindow=h<400;require(outer.getVerticalScrollBar().isVisible()==shortWindow,"scroll only when needed at "+w+" × "+h);
        var vp=outer.getViewport();require(vp.getViewRect().contains(editor) && vp.getViewRect().contains(submit),"draft and enqueue visible before scrolling at "+w+" × "+h);
        if(shortWindow){var bar=outer.getVerticalScrollBar();bar.setValue(bar.getMaximum());var first=p.waiting.getCellBounds(0,0);
            require(vp.getViewPosition().y>0 && vp.getViewRect().contains(SwingUtilities.convertRectangle(p.waiting,first,body)) && vp.getViewRect().contains(bounds(p.detail,body)),"waiting row and its actions reachable with outer scrollbar");vp.setViewPosition(new Point());}
        var image=new BufferedImage(w*scale,h*scale,BufferedImage.TYPE_INT_RGB);var g=image.createGraphics();g.scale(scale,scale);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        p.printAll(g);g.dispose();return image;
    }
    static void emptyDraft()throws Exception{
        theme(false);var p=new QueuePanelView();p.room.setText("会话：00000000-0000-4000-8000-00000000…");p.mode.setText("启用队列…");p.setCompose(true,true);p.rows(List.of());
        p.setSize(320,320);for(int n=0;n<3;n++)layout(p);var outer=(JScrollPane)p.getComponent(0);var vp=outer.getViewport();var body=(JComponent)vp.getView();
        require(!p.attachments.isVisible() && !p.addTask.isEnabled(),"empty draft starts without files or a live enqueue action");
        for(var c:new JComponent[]{p.more,p.chooseFiles,p.addTask,p.mode})require(vp.getViewRect().contains(bounds(c,body)),"long session label must leave action visible: "+c);
        int originalY=bounds(p.addTask,body).y;p.attachments.showFiles(List.of(Path.of("Spec.md")));for(int n=0;n<3;n++)layout(p);
        require(bounds(p.addTask,body).y>originalY,"attachments add space only when present");p.attachments.showFiles(List.of());for(int n=0;n<3;n++)layout(p);
        require(bounds(p.addTask,body).y==originalY,"removing the final file closes the attachment area");
    }
    public static void main(String[] args)throws Exception{SwingUtilities.invokeAndWait(()->{try{
        emptyDraft();review(false,320,510,1);review(true,320,320,1);
        var pair=new BufferedImage(728,520,BufferedImage.TYPE_INT_RGB);var comparison=pair.createGraphics();comparison.setColor(new Color(0xc8cdd5));comparison.fillRect(0,0,728,520);comparison.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        for(boolean dark:new boolean[]{false,true}){var image=review(dark,360,520,2);if(args.length>0){ImageIO.write(image,"png",Path.of(args[0],dark?"queue-paused-dark.png":"queue-active-light.png").toFile());comparison.drawImage(image,dark?368:0,0,360,520,null);}}
        comparison.dispose();if(args.length>0)ImageIO.write(pair,"png",Path.of(args[0],"queue-panel-comparison.png").toFile());
        System.out.println("PanelLayoutReview: narrow, short, light, dark layouts passed");
    }catch(Exception ex){throw new RuntimeException(ex);}});}
}
