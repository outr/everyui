#!/usr/bin/perl
# A server for swift/pincheck's checks of a pinned origin, over TLS with a certificate of its own, run on the Mac by
# tools/tvos-mac-check.sh (macOS's own perl has IO::Socket::SSL):
#
#   perl server.pl <cert.pem> <key.pem> <log>     prints "port <n>" once it listens, on 127.0.0.1 alone
#
# It wants "Authorization: old" or "new", words made up for the checks, and logs a line for every request it reads:
# "<path> <old, new or none>", then " cookie", " origin" or " twice" where one it should not have came with it.
#   /ok           200, its body the same line
#   /away         302 to /landed
#   /locked       401 unless it is "new"
#   /picture.png  a picture of one pixel
#   /socket       a WebSocket, which says "hello"; 401 unless it is "new"
use strict;
use warnings;
use IO::Socket::SSL;
use Digest::SHA qw(sha1_base64);
use MIME::Base64 qw(decode_base64);

my ($cert, $key, $log) = @ARGV;
my $PIXEL = decode_base64('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==');
$SIG{CHLD} = 'IGNORE';
$SIG{PIPE} = 'IGNORE';
$| = 1;

my $server = IO::Socket::SSL->new(LocalAddr => '127.0.0.1', LocalPort => 0, Listen => 32, ReuseAddr => 1,
  SSL_server => 1, SSL_cert_file => $cert, SSL_key_file => $key, SSL_startHandshake => 0) or die "no server: $!\n";
print 'port ' . $server->sockport() . "\n";

sub logged {
  open my $to, '>>', $log or return;
  syswrite $to, "$_[0]\n";
  close $to;
}

sub answer {
  my ($c, $status, $body, @headers) = @_;
  print $c join("\r\n", "HTTP/1.1 $status", 'Content-Length: ' . length($body), @headers, '', '') . $body;
}

sub serve {
  my $c = shift;
  while (defined(my $first = <$c>)) {
    my (undef, $path) = split ' ', $first;
    my (%h, $twice);
    while (defined(my $line = <$c>)) {
      $line =~ s/\r?\n$//;
      last if $line eq '';
      my ($name, $value) = split /:\s*/, $line, 2;
      $twice = 1 if exists $h{lc $name} && lc $name eq 'authorization';
      $h{lc $name} = $value;
    }
    my $auth = $h{authorization} // 'none';
    my $said = "$path $auth" . (exists $h{cookie} ? ' cookie' : '') . (exists $h{origin} ? ' origin' : '') .
      ($twice ? ' twice' : '');
    logged($said);
    if ($path eq '/away') { answer($c, '302 Found', '', 'Location: /landed') }
    elsif (($path eq '/locked' || $path eq '/socket') && $auth ne 'new') {
      answer($c, '401 Unauthorized', 'no', 'WWW-Authenticate: Basic realm="pincheck"');
    }
    elsif ($path eq '/socket') {
      my $accept = sha1_base64($h{'sec-websocket-key'} . '258EAFA5-E914-47DA-95CA-C5AB0DC85B11') . '=';
      print $c join("\r\n", 'HTTP/1.1 101 Switching Protocols', 'Upgrade: websocket', 'Connection: Upgrade',
        "Sec-WebSocket-Accept: $accept", '', '') . "\x81\x05hello";
      # whatever is said to it is not read as a request; it goes on until the other end closes
      my $rest;
      while (read $c, $rest, 1) { }
      return;
    }
    elsif ($path eq '/picture.png') { answer($c, '200 OK', $PIXEL, 'Content-Type: image/png') }
    else { answer($c, '200 OK', $said, 'Content-Type: text/plain', 'Set-Cookie: kept=yes') }
  }
}

while (1) {
  my $c = $server->accept() or next;
  my $pid = fork();
  if (defined $pid && $pid == 0) {
    # (the handshake in the child, so one that is never finished holds up nobody)
    if (IO::Socket::SSL->start_SSL($c, SSL_server => 1, SSL_cert_file => $cert, SSL_key_file => $key)) { serve($c) }
    exit 0;
  }
  close $c;
}
