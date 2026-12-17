import javax.swing.*;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

final class LocalLogin {
    // Windows DPAPI binds the encrypted password to the current Windows user.
    // The password travels via standard input, never as a command argument.
    static String vault(String pass) throws Exception {
        String script = """
            $ErrorActionPreference='Stop'
            Add-Type -AssemblyName System.Security
            $dir=Join-Path $env:LOCALAPPDATA 'InvestLab'
            $file=Join-Path $dir 'root.dpapi'
            $scope=[System.Security.Cryptography.DataProtectionScope]::CurrentUser
            """;
        script += pass==null ? """
            if(Test-Path -LiteralPath $file){
                $data=[IO.File]::ReadAllBytes($file)
                $bytes=[System.Security.Cryptography.ProtectedData]::Unprotect($data,$null,$scope)
                [Console]::Write([Convert]::ToBase64String($bytes))
            }
            """ : """
            $bytes=[Convert]::FromBase64String([Console]::ReadLine())
            $data=[System.Security.Cryptography.ProtectedData]::Protect($bytes,$null,$scope)
            [IO.Directory]::CreateDirectory($dir) | Out-Null
            [IO.File]::WriteAllBytes($file,$data)
            """;
        String exe=System.getenv("SystemRoot")+"/System32/WindowsPowerShell/v1.0/powershell.exe";
        Process p=new ProcessBuilder(exe,"-NoProfile","-NonInteractive","-Command",script)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try(var out=p.getOutputStream()){
            if(pass!=null) out.write((Base64.getEncoder().encodeToString(pass.getBytes(StandardCharsets.UTF_8))+"\n").getBytes(StandardCharsets.US_ASCII));
        }
        byte[] result=p.getInputStream().readAllBytes();
        if(p.waitFor()!=0) throw new java.io.IOException();
        return result.length==0?null:new String(Base64.getDecoder().decode(result),StandardCharsets.UTF_8);
    }

    static Store connect() throws Exception {
        boolean windows=System.getProperty("os.name").startsWith("Windows");
        String pass=System.getenv("INVEST_DB_PASSWORD");
        if(pass==null && windows){
            try{pass=vault(null);}catch(Exception unavailable){pass=null;}
        }
        while(true){
            boolean entered=pass==null;
            var remember=new JCheckBox("Запомнить для этого пользователя Windows",windows);
            if(entered){
                var field=new JPasswordField(22);
                Object[] items={"Пароль MySQL для root на этом компьютере",field,windows?remember:""};
                if(JOptionPane.showConfirmDialog(null,items,"MySQL • localhost:3306",
                    JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return null;
                pass=new String(field.getPassword());
            }
            try{
                Store store=new Store("root",pass);
                if(entered && remember.isSelected()){
                    try{vault(pass);}catch(Exception ex){
                        JOptionPane.showMessageDialog(null,"Подключено. Сохранить пароль не удалось.");
                    }
                }
                return store;
            }catch(SQLException e){
                if(e.getErrorCode()!=1045)throw e;
                JOptionPane.showMessageDialog(null,"MySQL отклонил пароль root. Попробуйте ещё раз.");
                pass=null;
            }
        }
    }
}
