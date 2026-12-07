package local.acp.diagnostics;

import java.awt.*;
import java.awt.geom.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Small visual vocabulary for the native tool window. Colors are resolved at paint time. */
final class QueueStyle {
    enum Mark implements Icon {
        CONTROLS, CURRENT, LIST, DRAFT, STATS;
        public int getIconWidth(){return 16;}
        public int getIconHeight(){return 16;}
        public void paintIcon(Component c, Graphics g, int x, int y){
            Graphics2D p=(Graphics2D)g.create();
            try {
                p.translate(x,y);p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                p.setColor(c.getForeground());p.setStroke(new BasicStroke(1.45f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                switch(this){
                    case CONTROLS -> {p.drawLine(2,5,6,5);p.drawOval(6,3,4,4);p.drawLine(10,5,14,5);p.drawLine(2,11,4,11);p.drawOval(4,9,4,4);p.drawLine(8,11,14,11);}
                    case CURRENT -> {var path=new Path2D.Float();path.moveTo(4,2.5);path.lineTo(13,8);path.lineTo(4,13.5);path.closePath();p.draw(path);}
                    case STATS -> {p.drawLine(2,13,14,13);p.drawLine(4,10,4,7);p.drawLine(8,10,8,3);p.drawLine(12,10,12,5);}
                    case LIST -> {for(int i:new int[]{4,8,12}){p.fill(new Ellipse2D.Float(1.5f,i-1,2,2));p.drawLine(6,i,14,i);}}
                    case DRAFT -> {var path=new Path2D.Float();path.moveTo(3,9.5);path.lineTo(10.5,2);path.lineTo(14,5.5);path.lineTo(6.5,13);path.lineTo(2,14);path.closePath();p.draw(path);p.drawLine(9,4,12,7);}
                }
            } finally {p.dispose();}
        }
    }

    enum Delivery { OFF("未启用", "Label.foreground"), ON("已开启", "Component.successFocusColor"),
        WINDOW_WAIT("等待自动续发", "Component.warningFocusColor"), PAUSED("后续已暂停", "Component.warningFocusColor"), STOPPED("本轮已停止", "Component.errorFocusColor");
        final String label,tone;
        Delivery(String label,String tone){this.label=label;this.tone=tone;}
    }
    static Color color(String key,Color fallback){Color c=UIManager.getColor(key);return c==null?fallback:c;}
    static Color mix(Color a,Color b,int weight){return new Color((a.getRed()*(100-weight)+b.getRed()*weight)/100,(a.getGreen()*(100-weight)+b.getGreen()*weight)/100,(a.getBlue()*(100-weight)+b.getBlue()*weight)/100);}
    static class Badge extends JLabel {
        Delivery delivery=Delivery.OFF;
        Badge(){super(Delivery.OFF.label);setBorder(new EmptyBorder(3,9,3,9));}
        void showDelivery(Delivery d){if(d!=delivery){delivery=d;setText(d.label);repaint();}}
        protected void paintComponent(Graphics g){
            var p=(Graphics2D)g.create();try{p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                Color base=color("Panel.background",getBackground());p.setColor(mix(base,color(delivery.tone,getForeground()),16));
                p.fillRoundRect(0,0,getWidth(),getHeight(),getHeight(),getHeight());
            }finally{p.dispose();}super.paintComponent(g);
        }
    }
    enum Weight { QUIET, OUTLINE, PRIMARY }
    static JButton button(String title,Weight weight){return new ActionButton(title,weight);}
    private static double luminance(Color c){return .2126*linear(c.getRed())+.7152*linear(c.getGreen())+.0722*linear(c.getBlue());}
    private static double linear(int part){double x=part/255.;return x<=.04045?x/12.92:Math.pow((x+.055)/1.055,2.4);}
    /** Standard JButton model, keyboard actions and accessibility; paint the three emphasis levels consistently. */
    private static final class ActionButton extends JButton {
        private final Weight weight;
        ActionButton(String title,Weight weight){super(title);this.weight=weight;setOpaque(false);setContentAreaFilled(false);setBorderPainted(false);setRolloverEnabled(true);setBorder(new EmptyBorder(4,9,4,9));}
        @Override public Dimension getPreferredSize(){var fm=getFontMetrics(getFont());var in=getInsets();return new Dimension(fm.stringWidth(getText())+in.left+in.right,fm.getHeight()+in.top+in.bottom);}
        @Override protected void paintComponent(Graphics g){
            var p=(Graphics2D)g.create();try{
                p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                Color base=color("Panel.background",getBackground()),fg=color("Label.foreground",getForeground());
                Color accent=color("Button.default.startBackground",color("Focus.color",new Color(0x2f61cf)));
                Color edge=color("Component.borderColor",mix(base,fg,35));boolean live=isEnabled(),press=getModel().isArmed()&&getModel().isPressed(),hover=getModel().isRollover();
                boolean primary=weight==Weight.PRIMARY;Color fill=primary?(live?accent:mix(base,fg,12)):base;
                if(live&&(press||hover))fill=mix(fill,fg,press?17:8);
                if(primary||press||hover){p.setColor(fill);p.fillRoundRect(1,1,getWidth()-2,getHeight()-2,8,8);}
                if(weight==Weight.OUTLINE||hasFocus()){p.setStroke(new BasicStroke(hasFocus()?2f:1f));p.setColor(hasFocus()?color("Component.focusColor",accent):edge);p.drawRoundRect(1,1,getWidth()-3,getHeight()-3,8,8);}
                Color ink=primary&&live?(luminance(fill)>.179?Color.BLACK:Color.WHITE):fg;
                if(primary&&hasFocus()){p.setColor(ink);p.setStroke(new BasicStroke(1f));p.drawRoundRect(3,3,getWidth()-7,getHeight()-7,6,6);}
                if(!live)ink=color("Label.disabledForeground",mix(base,fg,56));p.setColor(ink);p.setFont(getFont());var fm=p.getFontMetrics();String s=getText();p.drawString(s,(getWidth()-fm.stringWidth(s))/2,(getHeight()-fm.getHeight())/2+fm.getAscent());
            }finally{p.dispose();}
        }
    }
    static JLabel heading(String text,Mark icon){var h=new JLabel(text,icon,SwingConstants.LEADING);h.setIconTextGap(7);h.setFont(h.getFont().deriveFont(Font.BOLD));return h;}
    static JPanel band(LayoutManager layout){return new JPanel(layout){@Override protected void paintComponent(Graphics g){super.paintComponent(g);g.setColor(mix(getBackground(),color("Label.foreground",getForeground()),4));g.fillRect(0,0,getWidth(),getHeight());}};}
    static JPanel flat(LayoutManager layout){var panel=new JPanel(layout);panel.setOpaque(false);return panel;}
    static JPanel inline(Component... children){var p=flat(new FlowLayout(FlowLayout.LEADING,0,0));for(var child:children)p.add(child);return p;}
    static JComponent rule(){return new JComponent(){public Dimension getPreferredSize(){return new Dimension(1,1);}protected void paintComponent(Graphics g){g.setColor(color("Component.borderColor",mix(getBackground(),getForeground(),25)));g.fillRect(0,0,getWidth(),getHeight());}};}
}
