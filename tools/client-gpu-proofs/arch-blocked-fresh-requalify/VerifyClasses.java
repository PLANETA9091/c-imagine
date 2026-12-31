public class VerifyClasses {
 public static void main(String[] args)throws Exception{
  for(String c:args){var cl=Class.forName(c,false,VerifyClasses.class.getClassLoader());System.out.println("JVM verified "+cl.getName()+" methods="+cl.getDeclaredMethods().length);}
 }
}
