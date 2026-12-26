# Makes ui/Search.kt from ui/MainActivity.kt: every setting, where it is, and its control when that needs nothing but the settings.
# perl tool/make_search.pl app/src/main/java/com/glasskeyboard/app/ui/MainActivity.kt > app/src/main/java/com/glasskeyboard/app/ui/Search.kt
use strict; use utf8; use open qw(:std :utf8);
my %page = (Theme=>"theme", Keys=>"keys", Space=>"space", Icons=>"icons", Languages=>"languages", Typing=>"typing", Layout=>"layout", Feel=>"feel", Clipboard=>"clipboard", Stickers=>"stickers", Updates=>"updates", About=>"about", App=>"app");
my %fine = map { $_ => 1 } qw(p it to listOf null true false if else reset hint format SwitchRow SliderRow ChoiceRow ColourRow);
my ($cur, $group, @out, %seen) = (undef, '');
open my $h, '<', $ARGV[0] or die;

# The source of a row's control, or null when it uses something only its page has
sub control {
  my ($line, $at) = @_;
  my $mask = $line; $mask =~ s/"((?:[^"\\]|\\.)*)"/'"' . ('_' x length $1) . '"'/ge;
  my $deep = 1; my $i = $at;
  for (; $i < length $mask; $i++) { my $c = substr $mask, $i, 1; $deep++ if $c eq '{'; if ($c eq '}') { $deep--; last unless $deep } }
  return if $deep;
  my $src = substr $line, $at, $i - $at; my $m = substr $mask, $at, $i - $at;
  return if $src =~ /^\s*LinkRow/ || $src =~ /\$(?!it\b)/;
  $src =~ s/Icons\.(AutoMirrored\.)?Rounded\.\w+/null/; $m =~ s/Icons\.(AutoMirrored\.)?Rounded\.\w+/null/;
  $m =~ s/"_*"/ /g; $m =~ s/\.\s*[A-Za-z_]\w*//g;
  for ($m =~ /\b([A-Za-z_]\w*)/g) { return unless $fine{$_} }
  $src =~ s/^\s+|\s+$//g; return $src;
}
sub add {
  my ($t, $hint, $more, $src) = @_;
  my $k = "$cur|$group|$t";
  # A group whose own choice has no title: that choice is the group's control
  if (defined $seen{$k}) { my $o = $out[$seen{$k}]; if ($src && !$o->[5]) { $o->[1] ||= $hint; $o->[4] = $more; $o->[5] = $src } return }
  $seen{$k} = @out; push @out, [$t, $hint, $cur, $group, $more, $src];
}
while (my $l = <$h>) {
  if ($l =~ /^(?:private |internal )?fun (?:<.*?> )?(\w+)\(/) {
    my $f = $1; $group = '';
    if ($f =~ /^(\w+)Page$/ && $page{$1}) { $cur = $page{$1} } elsif ($f eq 'PackList') { $cur = 'theme' } elsif ($f =~ /^(Home|SearchResults|UpdatePopup|PackPreview|LauncherIconDialog)$/) { $cur = undef }
    next;
  }
  next unless $cur;
  if ($l =~ /\bGroup\(/) { $group = $l =~ /\bGroup\("([^"\$]+)"\)/ ? $1 : ''; add($group, '', '', undef) if $group }
  while ($l =~ /\b(SwitchRow|SliderRow|ChoiceRow|ColourRow|LinkRow)\(([^\n]*)/g) {
    my ($kind, $rest, $start) = ($1, $2, $-[0]);
    my $src; if (substr($l, 0, $start) =~ /\brow \{ $/) { $src = control($l, $start) }
    my @s = $rest =~ /"((?:[^"\\]|\\.)*)"/g;
    my $opts = $kind eq 'ChoiceRow' ? join(' ', $rest =~ /\bto "((?:[^"\\\$]|\\.)*)"/g) : '';
    if ($kind eq 'ChoiceRow' && $rest =~ /^null/) { add($group, '', $opts, $src) if $group; next }
    my $t;
    # A name that depends on something: both, with | between them
    if ($rest =~ /^(?:null, )?if \(.*?\) "([^"]+)" else "([^"]+)"/) { $t = "$1|$2"; @s = grep { $_ ne $1 && $_ ne $2 && / / } @s }
    elsif ($rest =~ /^(?:(?:null|Icons[\w.]+), )?"/) { $t = shift @s } else { next }
    next unless defined $t && $t ne '' && $t !~ /\$/;
    my $hint = ''; for (@s) { next if /\$/ || /^%/ || length($_) < 8 || !/ / || index($opts, $_) >= 0; $hint = $_; last }
    add($t, $hint, $opts, $src);
  }
}
print <<'K';
package com.glasskeyboard.app.ui

import androidx.compose.runtime.Composable
import com.glasskeyboard.app.data.Prefs

/** One setting for the search on the home page: its name, its explanation, the page and group it is in, the names of its choices, and its control. Made by tool/make_search.pl. */
class Find(val title: String, val hint: String, val page: String, val group: String, val more: String, val control: (@Composable (Prefs) -> Unit)?)

internal val SEARCH = listOf(
K
for (@out) { my ($t, $hi, $pg, $g, $m, $s) = @$_; print qq~    Find("$t", "$hi", "$pg", "$g", "$m", ~ . ($s ? "{ p -> $s }" : 'null') . "),\n" }
print ")\n";
