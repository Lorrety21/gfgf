import java.sql.*;
import java.math.BigDecimal;
import java.security.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.util.*;

class Store {
    final Connection db;
    int user;
    final Random random = new Random();

    Store(String login, String pass) throws Exception {
        db = DriverManager.getConnection("jdbc:mysql://127.0.0.1:3306/?connectTimeout=3000&socketTimeout=5000", login, pass);
        try (var input=Store.class.getResourceAsStream("/schema.sql");
             var stmt=db.createStatement()) {
            if(input==null) throw new SQLException("В сборке отсутствует schema.sql");
            String script=new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
            for(String sql:script.split(";")) if(!sql.isBlank()) stmt.execute(sql.trim());
        } catch(Exception e){
            db.close();
            throw e;
        }
    }
    PreparedStatement prepare(String sql,Object... args) throws SQLException {
        var p=db.prepareStatement(sql);
        for(int i=0;i<args.length;i++) p.setObject(i+1,args[i]);
        return p;
    }
    int update(String sql,Object... args) throws SQLException {
        try(var p=prepare(sql,args)){return p.executeUpdate();}
    }
    List<Object[]> rows(String sql,Object... args) throws SQLException {
        var list=new ArrayList<Object[]>();
        try(var p=prepare(sql,args);var r=p.executeQuery()){
            while(r.next()){
                Object[] row=new Object[r.getMetaData().getColumnCount()];
                for(int i=0;i<row.length;i++) row[i]=r.getObject(i+1);
                list.add(row);
            }
        }
        return list;
    }
    static byte[] hash(char[] pass,byte[] salt) throws Exception {
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(new PBEKeySpec(pass,salt,120000,256)).getEncoded();
    }
    void login(String email,char[] pass) throws Exception {
        var data=rows("SELECT id,salt,digest FROM users WHERE email=?",email);
        if(data.isEmpty() || !MessageDigest.isEqual(hash(pass,(byte[])data.get(0)[1]),(byte[])data.get(0)[2]))
            throw new IllegalArgumentException("Проверьте почту и пароль");
        user=(int)data.get(0)[0];
    }
    void save(String name,String phone,String email,char[] pass) throws Exception {
        if(name.isBlank() || name.length()>120 || !phone.matches("[+]?[0-9]{10,15}") ||
           !email.matches("[^ @]+@[^ @]+[.][^ @]+") || email.length()>150)
            throw new IllegalArgumentException("Проверьте ФИО, почту и телефон (10–15 цифр, допускается + в начале)");
        if(pass.length==0) update("UPDATE users SET full_name=?,phone=?,email=? WHERE id=?",name,phone,email,user);
        else {
            if(pass.length<8) throw new IllegalArgumentException("Минимум 8 символов пароля");
            byte[] salt=new byte[16];
            new SecureRandom().nextBytes(salt);
            update("UPDATE users SET full_name=?,phone=?,email=?,salt=?,digest=? WHERE id=?",name,phone,email,salt,hash(pass,salt),user);
        }
    }
    interface Action { void run() throws Exception; }
    void transaction(Action action) throws Exception {
        db.setAutoCommit(false);
        try {action.run(); db.commit();}
        catch(Exception e){db.rollback(); throw e;}
        finally {db.setAutoCommit(true);}
    }
    void tick() throws Exception {
        transaction(()->{
            for(var row:rows("SELECT code,rate FROM currencies WHERE code!='RUB' ORDER BY code FOR UPDATE")){
                var rate=((BigDecimal)row[1]).add(BigDecimal.valueOf(random.nextInt(201)-100,2)).max(new BigDecimal("0.01"));
                update("UPDATE currencies SET rate=? WHERE code=?",rate,row[0]);
                update("INSERT INTO quotes(code,rate) VALUES(?,?)",row[0],rate);
            }
        });
    }
    void trade(String code,int n,boolean buy,BigDecimal shown) throws Exception {
        if(n<=0 || code.equals("RUB")) throw new IllegalArgumentException("Укажите положительное целое количество");
        transaction(()->{
            var price=(BigDecimal)rows("SELECT rate FROM currencies WHERE code=? FOR UPDATE",code).get(0)[0];
            if(price.compareTo(shown)!=0) throw new IllegalArgumentException("Курс изменился. Повторите операцию");
            var qty=BigDecimal.valueOf(n);
            var cost=price.multiply(qty);
            var debit=buy?cost:qty;
            if(update("UPDATE balances SET amount=amount-? WHERE uid=? AND code=? AND amount>=?",debit,user,buy?"RUB":code,debit)!=1)
                throw new IllegalArgumentException("Недостаточно средств");
            var credit=buy?qty:cost;
            update("INSERT INTO balances VALUES(?,?,?) ON DUPLICATE KEY UPDATE amount=amount+?",user,buy?code:"RUB",credit,credit);
            update("INSERT INTO trades(uid,code,side,qty,rate) VALUES(?,?,?,?,?)",user,code,buy?"BUY":"SELL",n,price);
        });
    }
}
