package main

import (
 "fmt"
 "io"
 "log"
 "net"
 "os"
 "strconv"
 "time"
 "golang.org/x/crypto/ssh"
)

func main() {
 port, err := strconv.Atoi(os.Args[1])
 if err != nil || port < 1 || port > 65535 { log.Fatal("invalid port") }
 cfg := &ssh.ClientConfig{
  BannerCallback: ssh.BannerDisplayStderr(), User: "nokey", Timeout: 12*time.Second,
  HostKeyAlgorithms: []string{ssh.KeyAlgoED25519},
  HostKeyCallback: func(_ string, _ net.Addr, k ssh.PublicKey) error {
   if ssh.FingerprintSHA256(k) != "SHA256:pG6qrBxubYfWa1Zadu/V0NUgjEDiBds/7e2xzte/QNM" { return fmt.Errorf("host key mismatch") }
   return nil
  },
 }
 log.Print("dial")
 client, err := ssh.Dial("tcp", "localhost.run:22", cfg)
 if err != nil { log.Fatal(err) }
 defer client.Close()
 log.Print("authenticated")
 listener, err := client.Listen("tcp", "127.0.0.1:80")
 if err != nil { log.Fatal(err) }
 defer listener.Close()
 log.Print("forwarded")
 session, err := client.NewSession()
 if err != nil { log.Fatal(err) }
 session.Stdout, session.Stderr = os.Stdout, os.Stderr
 if err = session.Start("--output json"); err != nil { log.Fatal(err) }
 log.Print("session started")
 go func() { session.Wait(); client.Close() }()
 go func() {
  for range time.Tick(25*time.Second) {
   if _,_,err := client.SendRequest("keepalive@openssh.com",true,nil); err != nil { client.Close(); return }
  }
 }()
 slots := make(chan struct{}, 16)
 for {
  remote, err := listener.Accept()
  if err != nil { return }
  select { case slots <- struct{}{}: default: remote.Close(); continue }
  go func(r net.Conn) {
   defer func(){ <-slots }()
   defer r.Close()
   local, err := net.DialTimeout("tcp",net.JoinHostPort("127.0.0.1",strconv.Itoa(port)),3*time.Second)
   if err != nil { return }
   defer local.Close()
   local.SetDeadline(time.Now().Add(2*time.Minute))
   go func(){ io.Copy(local,r); local.(*net.TCPConn).CloseWrite() }()
   io.Copy(r,local)
  }(remote)
 }
}
