import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.util.List;

public class Main extends JPanel {
    static final Color ink=new Color(22,42,69), teal=new Color(0,118,107);
    final Store s;
    final Timer timer;
    final JLabel status=new JLabel(" ");
    Main(Store store){
        super(new BorderLayout(18,18));
        s=store;
        timer=new Timer(2000,e->attempt(()->{s.tick(); refresh();}));
        setBorder(BorderFactory.createEmptyBorder(24,32,24,32));
        login();
    }
    void attempt(Store.Action action){
        try{action.run();}
        catch(Exception e){
            timer.stop();
            String msg=e instanceof NumberFormatException?"Введите целое число от 1 до 2147483647":
                e instanceof java.sql.SQLIntegrityConstraintViolationException?"Проверьте уникальность почты и допустимость данных":e.getMessage();
            JOptionPane.showMessageDialog(this,msg,"Проверка данных",JOptionPane.WARNING_MESSAGE);
            if(chart!=null) timer.start();
        }
    }
    JButton button(String text,Store.Action action){
        var b=new JButton(text);
        b.setBackground(teal); b.setForeground(Color.WHITE); b.setFocusPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(12,21,12,21));
        b.addActionListener(e->attempt(action));
        return b;
    }
    // Общий шаблон всех сцен
    void scene(String title,JComponent body,Store.Action back){
        timer.stop(); chart=null; removeAll();
        var bar=new JPanel(new BorderLayout());
        var h=new JLabel("Капитал    /    "+title);
        h.setFont(h.getFont().deriveFont(Font.BOLD,24f)); h.setForeground(ink);
        bar.add(h);
        if(back!=null) bar.add(button(title.equals("Главное меню")?"Выйти":"←  Назад",back),"East");
        add(bar,"North"); add(body);
        status.setForeground(teal); status.setText("Учебный счёт   •   MySQL  /  localhost");
        add(status,"South"); revalidate(); repaint();
    }
    JPanel form(JComponent... items){
        var grid=new JPanel(new GridLayout(0,1,0,9));
        grid.setPreferredSize(new Dimension(435,items.length*45));
        for(var item:items) grid.add(item);
        var wrap=new JPanel(new GridBagLayout()); wrap.add(grid); return wrap;
    }
    void login(){
        s.user=0;
        var email=new JTextField("demo@example.com");
        var pass=new JPasswordField();
        scene("Вход",form(new JLabel("Электронная почта"),email,new JLabel("Пароль"),pass,
            button("Войти",()->{s.login(email.getText().trim(),pass.getPassword()); menu();})),null);
    }
    void menu(){
        scene("Главное меню",form(button("Аккаунт",this::account),button("Финансы",this::finance),
            button("График и сделки",this::market)),this::login);
    }
    void account() throws Exception {
        var u=s.rows("SELECT full_name,phone,email FROM users WHERE id=?",s.user).get(0);
        var name=new JTextField(u[0].toString());
        var phone=new JTextField(u[1].toString());
        var email=new JTextField(u[2].toString());
        var pass=new JPasswordField();
        scene("Аккаунт",form(new JLabel("ФИО"),name,new JLabel("Телефон"),phone,new JLabel("Почта"),email,
            new JLabel("Новый пароль • оставьте пустым для сохранения старого"),pass,
            button("Сохранить",()->{
                s.save(name.getText().trim(),phone.getText().trim(),email.getText().trim(),pass.getPassword());
                pass.setText(""); status.setText("Изменения сохранены");
            })),this::menu);
    }
    JTable table(String... headers){
        var t=new JTable(new DefaultTableModel(headers,0){
            public boolean isCellEditable(int r,int c){return false;}
        });
        t.setRowHeight(32); t.setSelectionBackground(new Color(191,232,224));
        t.setSelectionForeground(ink); t.setForeground(ink);
        t.setShowVerticalLines(false); t.setFillsViewportHeight(true);
        t.getTableHeader().setReorderingAllowed(false);
        return t;
    }
    void finance() throws Exception {
        var t=table("Валюта","Остаток","Курс, ₽","Стоимость, ₽");
        BigDecimal total=BigDecimal.ZERO;
        for(var r:s.rows("SELECT code,amount,rate,ROUND(amount*rate,2) FROM balances JOIN currencies USING(code) WHERE uid=? AND amount>0 ORDER BY code",s.user)){
            ((DefaultTableModel)t.getModel()).addRow(r);
            total=total.add((BigDecimal)r[3]);
        }
        scene("Финансы",new JScrollPane(t),this::menu);
        status.setText("Итого   "+total+" ₽");
    }
    Chart chart;
    JTable rates;
    JComboBox<String> currency;
    JTextField count;
    void market() throws Exception {
        var body=new JPanel(new BorderLayout(12,12));
        var plot=new Chart();
        body.add(plot);
        var bottom=new JPanel(new BorderLayout());
        rates=table("Валюта","Курс, ₽","Изменение, ₽","В наличии");
        rates.addMouseListener(new java.awt.event.MouseAdapter(){
            public void mousePressed(java.awt.event.MouseEvent e){
                int row=rates.rowAtPoint(e.getPoint());
                if(row>=0) currency.setSelectedIndex(row);
            }
        });
        var scroll=new JScrollPane(rates); scroll.setPreferredSize(new Dimension(600,135));
        bottom.add(scroll);
        var controls=new JPanel(new FlowLayout(FlowLayout.LEFT,12,10));
        currency=new JComboBox<>();
        for(var r:s.rows("SELECT code FROM currencies WHERE code!='RUB' ORDER BY code")) currency.addItem((String)r[0]);
        currency.setSelectedItem("USD");
        controls.add(currency); controls.add(new JLabel("Количество"));
        count=new JTextField("1",7); controls.add(count);
        controls.add(button("Купить",()->deal(true))); controls.add(button("Продать",()->deal(false)));
        bottom.add(controls,"South"); body.add(bottom,"South");
        scene("График и сделки",body,this::menu);
        chart=plot;
        currency.addActionListener(e->attempt(this::refresh));
        s.tick(); refresh(); timer.start();
    }
    void deal(boolean buy) throws Exception {
        int i=currency.getSelectedIndex();
        var rate=(BigDecimal)rates.getValueAt(i,1);
        int n=Integer.parseInt(count.getText().trim());
        String code=(String)currency.getSelectedItem();
        s.trade(code,n,buy,rate);
        refresh();
        status.setText((buy?"Куплено ":"Продано ")+n+" "+code+" за "+rate.multiply(BigDecimal.valueOf(n))+" ₽");
    }
    void refresh() throws Exception {
        var m=(DefaultTableModel)rates.getModel();
        var data=s.rows("""
            SELECT c.code,c.rate,c.rate-COALESCE((SELECT q.rate FROM quotes q WHERE q.code=c.code
            ORDER BY id DESC LIMIT 1 OFFSET 1),c.rate),COALESCE(b.amount,0)
            FROM currencies c LEFT JOIN balances b ON b.code=c.code AND b.uid=?
            WHERE c.code!='RUB' ORDER BY c.code
            """,s.user);
        m.setRowCount(0); data.forEach(m::addRow);
        rates.setRowSelectionInterval(currency.getSelectedIndex(),currency.getSelectedIndex());
        chart.code=(String)currency.getSelectedItem();
        chart.points=s.rows("SELECT rate,DATE_FORMAT(ts,'%H:%i:%s') FROM quotes WHERE code=? ORDER BY id DESC LIMIT 60",chart.code);
        chart.repaint();
    }
    static class Chart extends JPanel {
        String code;
        List<Object[]> points=List.of();
        Chart(){setBackground(ink);}
        protected void paintComponent(Graphics g){
            super.paintComponent(g);
            if(points.isEmpty()) return;
            var p=(Graphics2D)g;
            p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            double[] v=points.stream().mapToDouble(a->((Number)a[0]).doubleValue()).toArray();
            double min=java.util.Arrays.stream(v).min().getAsDouble()-.1;
            double max=java.util.Arrays.stream(v).max().getAsDouble()+.1;
            int w=getWidth()-123,h=getHeight()-97;
            p.setColor(Color.WHITE); p.setFont(getFont().deriveFont(Font.BOLD,19f));
            p.drawString(code+" / RUB      "+points.get(0)[0]+" ₽",24,32);
            p.setFont(getFont().deriveFont(13f));
            for(int i=0;i<=4;i++){
                int y=54+h*i/4;
                p.setColor(new Color(60,79,103)); p.drawLine(87,y,87+w,y);
                p.setColor(Color.WHITE); p.drawString(String.format("%.2f",max-(max-min)*i/4),17,y+5);
            }
            p.drawString((String)points.get(0)[1],w+32,h+81);
            if(v.length>1)p.drawString((String)points.get(v.length-1)[1],87,h+81);
            p.setStroke(new BasicStroke(3)); p.setColor(new Color(75,226,194));
            int x0=0,y0=0;
            for(int i=0;i<v.length;i++){
                int x=87+w-w*i/Math.max(1,v.length-1),y=54+(int)(h*(max-v[i])/(max-min));
                if(i>0)p.drawLine(x0,y0,x,y); else p.fillOval(x-5,y-5,10,10);
                x0=x;y0=y;
            }
        }
    }
    public static void main(String[] args){
        SwingUtilities.invokeLater(()->{
            var user=new JTextField("root");
            var password=new JPasswordField();
            if(JOptionPane.showConfirmDialog(null,new Object[]{"Пользователь MySQL",user,"Пароль MySQL",password},
                "localhost  •  invest_lab",JOptionPane.OK_CANCEL_OPTION)!=0)return;
            try{
                var f=new JFrame("Капитал  •  Имитация инвестиций");
                f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
                f.setContentPane(new Main(new Store(user.getText(),new String(password.getPassword()))));
                f.setMinimumSize(new Dimension(760,640)); f.setSize(920,690);
                f.setLocationRelativeTo(null); f.setVisible(true);
            }catch(Exception e){JOptionPane.showMessageDialog(null,"Проверьте MySQL и импорт schema.sql\n"+e.getMessage());}
        });
    }
}
